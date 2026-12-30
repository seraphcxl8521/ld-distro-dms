package com.ld.dms.distributor.application.tenant;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.common.audit.SecurityAuditEvent;
import com.ld.dms.common.audit.SecurityAuditLogger;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.outbox.OutboxEvent;
import com.ld.dms.common.outbox.OutboxEventPublisher;
import com.ld.dms.common.page.PageQuery;
import com.ld.dms.common.page.PageResult;
import com.ld.dms.common.security.DataMasker;
import com.ld.dms.common.security.PasswordPolicy;
import com.ld.dms.common.security.PasswordService;
import com.ld.dms.common.security.PiiCryptoService;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.distributor.domain.DistributorCodeGenerator;
import com.ld.dms.distributor.domain.DistributorEntity;
import com.ld.dms.distributor.domain.DistributorStatus;
import com.ld.dms.distributor.domain.DistributorTreeConstants;
import com.ld.dms.distributor.domain.MobileValidator;
import com.ld.dms.distributor.domain.ReparentLogEntity;
import com.ld.dms.distributor.domain.TierChangeLogEntity;
import com.ld.dms.distributor.domain.TierChangeType;
import com.ld.dms.distributor.domain.TierEntity;
import com.ld.dms.distributor.infrastructure.mapper.DistributorMapper;
import com.ld.dms.distributor.infrastructure.mapper.ReparentLogMapper;
import com.ld.dms.distributor.infrastructure.mapper.TierChangeLogMapper;
import com.ld.dms.distributor.infrastructure.mapper.TierMapper;
import com.ld.dms.tenant.api.DistributorAuthSessionFacade;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 租户后台分销商管理服务：查询、明文手机号审计查看、审核、人工创建、冻结/解冻、人工调级、
 * 重置密码与变更历史查询。全部操作运行在当前已绑定的 TenantContext 下。
 * 移线与清退由关系树治理服务负责，不在本服务内实现。
 */
@Service
public class TenantDistributorService {

    private static final String CHANNEL_TENANT = "tenant";
    private static final String TARGET_DISTRIBUTOR = "DISTRIBUTOR";
    private static final String RESULT_SUCCESS = "SUCCESS";
    private static final String RESULT_FAIL = "FAIL";

    private static final String ACTION_PII_DECRYPT = "DISTRIBUTOR_PII_DECRYPT";
    private static final String ACTION_CREATE = "DISTRIBUTOR_CREATE";
    private static final String ACTION_APPROVE = "DISTRIBUTOR_APPROVE";
    private static final String ACTION_REJECT = "DISTRIBUTOR_REJECT";
    private static final String ACTION_FREEZE = "DISTRIBUTOR_FREEZE";
    private static final String ACTION_UNFREEZE = "DISTRIBUTOR_UNFREEZE";
    private static final String ACTION_TIER_ADJUST = "DISTRIBUTOR_TIER_ADJUST";
    private static final String ACTION_PASSWORD_RESET = "DISTRIBUTOR_PASSWORD_RESET";

    private static final String EVENT_TYPE_ACTIVATED = "DistributorActivated";
    private static final String AGGREGATE_TYPE_DISTRIBUTOR = "DISTRIBUTOR";

    private static final int CODE_GENERATE_MAX_ATTEMPTS = 5;

    private final DistributorMapper distributorMapper;
    private final TierMapper tierMapper;
    private final TierChangeLogMapper tierChangeLogMapper;
    private final ReparentLogMapper reparentLogMapper;
    private final PasswordService passwordService;
    private final PiiCryptoService piiCryptoService;
    private final DistributorAuthSessionFacade authSessionFacade;
    private final ObjectMapper objectMapper;
    private final ObjectProvider<OutboxEventPublisher> outboxEventPublisherProvider;

    public TenantDistributorService(DistributorMapper distributorMapper,
                                    TierMapper tierMapper,
                                    TierChangeLogMapper tierChangeLogMapper,
                                    ReparentLogMapper reparentLogMapper,
                                    PasswordService passwordService,
                                    PiiCryptoService piiCryptoService,
                                    DistributorAuthSessionFacade authSessionFacade,
                                    ObjectMapper objectMapper,
                                    ObjectProvider<OutboxEventPublisher> outboxEventPublisherProvider) {
        this.distributorMapper = distributorMapper;
        this.tierMapper = tierMapper;
        this.tierChangeLogMapper = tierChangeLogMapper;
        this.reparentLogMapper = reparentLogMapper;
        this.passwordService = passwordService;
        this.piiCryptoService = piiCryptoService;
        this.authSessionFacade = authSessionFacade;
        this.objectMapper = objectMapper;
        this.outboxEventPublisherProvider = outboxEventPublisherProvider;
    }

    public PageResult<DistributorSummaryView> listDistributors(DistributorPageQuery query) {
        long tenantId = TenantContext.requireTenantId();
        DistributorPageQuery q = query == null
                ? new DistributorPageQuery(null, null, null, null, null, null, null) : query;
        PageQuery page = q.page().validate();
        QueryWrapper<DistributorEntity> wrapper = buildFilterWrapper(tenantId, q);
        wrapper.orderByDesc("created_at").orderByDesc("id");

        Long total = distributorMapper.selectCount(wrapper);
        long totalCount = total == null ? 0L : total;
        if (totalCount == 0) {
            return new PageResult<>(List.of(), 0L, page.pageNo(), page.pageSize());
        }
        QueryWrapper<DistributorEntity> pageWrapper = wrapper.clone();
        // pageSize/offset 均来自已校验的整型 PageQuery，LIMIT 数值无注入面
        pageWrapper.last("LIMIT " + page.offset() + ", " + page.pageSize());
        List<DistributorEntity> rows = distributorMapper.selectList(pageWrapper);
        List<DistributorSummaryView> items = rows == null ? List.of()
                : rows.stream().map(TenantDistributorService::toSummary).toList();
        return new PageResult<>(items, totalCount, page.pageNo(), page.pageSize());
    }

    /**
     * 分销商全量树查询（不分页）：返回当前租户存活分销商的扁平列表，前端按 parentId 组装层级。
     * 存在筛选条件时，自动补齐命中节点的祖先节点，保证树形结构可展开查看。
     */
    public List<DistributorSummaryView> listDistributorTree(DistributorPageQuery query) {
        long tenantId = TenantContext.requireTenantId();
        DistributorPageQuery q = query == null
                ? new DistributorPageQuery(null, null, null, null, null, null, null) : query;
        QueryWrapper<DistributorEntity> wrapper = buildFilterWrapper(tenantId, q);
        wrapper.orderByAsc("depth").orderByAsc("id");
        List<DistributorEntity> matched = distributorMapper.selectList(wrapper);
        if (matched == null || matched.isEmpty()) {
            return List.of();
        }
        Map<Long, DistributorEntity> byId = new LinkedHashMap<>();
        for (DistributorEntity entity : matched) {
            byId.put(entity.getId(), entity);
        }
        if (hasFilter(q)) {
            Set<Long> ancestorIds = new LinkedHashSet<>();
            for (DistributorEntity entity : matched) {
                for (Long ancestorId : parseAncestorIds(entity.getAncestorPath())) {
                    if (!byId.containsKey(ancestorId)) {
                        ancestorIds.add(ancestorId);
                    }
                }
            }
            if (!ancestorIds.isEmpty()) {
                List<DistributorEntity> ancestors = distributorMapper.selectList(new QueryWrapper<DistributorEntity>()
                        .eq("tenant_id", tenantId)
                        .isNull("deleted_at")
                        .in("id", ancestorIds));
                if (ancestors != null) {
                    for (DistributorEntity ancestor : ancestors) {
                        byId.put(ancestor.getId(), ancestor);
                    }
                }
            }
        }
        return byId.values().stream()
                .sorted(Comparator.comparingInt((DistributorEntity entity) ->
                                entity.getDepth() == null ? 0 : entity.getDepth())
                        .thenComparing(DistributorEntity::getId))
                .map(TenantDistributorService::toSummary)
                .toList();
    }

    private QueryWrapper<DistributorEntity> buildFilterWrapper(long tenantId, DistributorPageQuery q) {
        QueryWrapper<DistributorEntity> wrapper = new QueryWrapper<DistributorEntity>()
                .eq("tenant_id", tenantId)
                .isNull("deleted_at")
                .eq(q.status() != null, "status", q.status())
                .eq(q.tierId() != null, "tier_id", q.tierId())
                .eq(notBlank(q.distributorNo()), "distributor_no", trim(q.distributorNo()))
                .eq(notBlank(q.inviteCode()), "invite_code", trim(q.inviteCode()));
        if (notBlank(q.mobile())) {
            wrapper.eq("mobile_hash", piiCryptoService.hmacBlindIndex(q.mobile().trim()));
        }
        if (notBlank(q.keyword())) {
            wrapper.like("nickname", q.keyword().trim());
        }
        return wrapper;
    }

    private static boolean hasFilter(DistributorPageQuery q) {
        return q.status() != null
                || q.tierId() != null
                || notBlank(q.distributorNo())
                || notBlank(q.inviteCode())
                || notBlank(q.mobile())
                || notBlank(q.keyword());
    }

    private static List<Long> parseAncestorIds(String ancestorPath) {
        if (ancestorPath == null || ancestorPath.isBlank()) {
            return List.of();
        }
        List<Long> ids = new java.util.ArrayList<>();
        for (String part : ancestorPath.split("/")) {
            if (part.isBlank()) {
                continue;
            }
            long id = Long.parseLong(part.trim());
            if (id != 0L) {
                ids.add(id);
            }
        }
        return ids;
    }

    public DistributorDetailView getDistributor(long distributorId) {
        long tenantId = TenantContext.requireTenantId();
        return toDetail(requireDistributor(tenantId, distributorId));
    }

    public PlainMobileView revealPlainMobile(long distributorId, long operatorId, String clientIp) {
        long tenantId = TenantContext.requireTenantId();
        try {
            DistributorEntity entity = requireDistributor(tenantId, distributorId);
            String plainMobile = piiCryptoService.decrypt(entity.getMobileEncrypted());
            if (plainMobile == null || plainMobile.isBlank()) {
                throw new BusinessException(ErrorCode.NOT_FOUND, "分销商未绑定手机号");
            }
            audit(tenantId, operatorId, ACTION_PII_DECRYPT, String.valueOf(distributorId), RESULT_SUCCESS, clientIp,
                    "mobileMasked=" + entity.getMobileMasked());
            return new PlainMobileView(distributorId, plainMobile);
        } catch (RuntimeException e) {
            audit(tenantId, operatorId, ACTION_PII_DECRYPT, String.valueOf(distributorId), RESULT_FAIL, clientIp,
                    "error=" + e.getClass().getSimpleName());
            throw e;
        }
    }

    @Transactional
    public DistributorDetailView createDistributor(CreateDistributorCommand command, long operatorId, String clientIp) {
        if (command == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "创建分销商命令不能为空");
        }
        String mobile = MobileValidator.normalizeAndValidate(command.mobile());
        PasswordPolicy.validate(command.password());
        long tenantId = TenantContext.requireTenantId();

        String mobileHash = piiCryptoService.hmacBlindIndex(mobile);
        Long duplicate = distributorMapper.selectCount(new QueryWrapper<DistributorEntity>()
                .eq("tenant_id", tenantId)
                .eq("mobile_hash", mobileHash)
                .isNull("deleted_at"));
        if (duplicate != null && duplicate > 0) {
            throw new BusinessException(ErrorCode.CONFLICT, "手机号已存在");
        }

        long parentId = command.parentId() == null ? DistributorTreeConstants.ROOT_PARENT_ID : command.parentId();
        if (parentId < DistributorTreeConstants.ROOT_PARENT_ID) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "上级分销商 ID 非法");
        }
        String ancestorPath;
        int depth;
        if (parentId > DistributorTreeConstants.ROOT_PARENT_ID) {
            DistributorEntity parent = requireActiveOrFrozenParent(tenantId, parentId);
            int parentDepth = parent.getDepth() == null ? 0 : parent.getDepth();
            if (parentDepth + 1 > DistributorTreeConstants.MAX_TREE_DEPTH) {
                throw new BusinessException(ErrorCode.DISTRIBUTOR_TREE_DEPTH_EXCEEDED);
            }
            String parentPath = parent.getAncestorPath() == null
                    ? DistributorTreeConstants.ROOT_ANCESTOR_PATH : parent.getAncestorPath();
            ancestorPath = parentPath + parent.getId() + "/";
            depth = parentDepth + 1;
        } else {
            parentId = DistributorTreeConstants.ROOT_PARENT_ID;
            ancestorPath = DistributorTreeConstants.ROOT_ANCESTOR_PATH;
            depth = 0;
        }

        TierEntity tier = command.tierId() != null
                ? requireTier(tenantId, command.tierId())
                : findLowestTier(tenantId);

        DistributorEntity entity = new DistributorEntity();
        entity.setTenantId(tenantId);
        entity.setDistributorNo(generateUniqueDistributorNo(tenantId));
        entity.setInviteCode(generateUniqueInviteCode(tenantId));
        entity.setMobileEncrypted(piiCryptoService.encrypt(mobile));
        entity.setMobileHash(mobileHash);
        entity.setMobileMasked(DataMasker.maskMobile(mobile));
        entity.setPasswordHash(passwordService.encode(command.password()));
        entity.setNickname(trimToNull(command.nickname()));
        entity.setParentId(parentId);
        entity.setAncestorPath(ancestorPath);
        entity.setDepth(depth);
        entity.setTierId(tier == null ? null : tier.getId());
        entity.setTierLevel(tier == null || tier.getTierLevel() == null ? 0 : tier.getTierLevel());
        entity.setStatus(DistributorStatus.ACTIVE);
        entity.setSettledSalesAmount(0L);
        entity.setSettledOrderCount(0);
        entity.setDirectActiveCount(0);
        entity.setDeleteToken(0L);
        distributorMapper.insert(entity);

        if (parentId > DistributorTreeConstants.ROOT_PARENT_ID) {
            incrementParentDirectActiveCount(tenantId, parentId);
        }
        publishDistributorActivated(tenantId, entity.getId());
        audit(tenantId, operatorId, ACTION_CREATE, String.valueOf(entity.getId()), RESULT_SUCCESS, clientIp,
                "distributorNo=" + entity.getDistributorNo() + ",parentId=" + parentId
                        + ",tierId=" + entity.getTierId());
        return toDetail(entity);
    }

    @Transactional
    public DistributorDetailView approve(long distributorId, long operatorId, String clientIp) {
        long tenantId = TenantContext.requireTenantId();
        DistributorEntity entity = requireDistributor(tenantId, distributorId);
        if (entity.getStatus() != DistributorStatus.PENDING) {
            throw new BusinessException(ErrorCode.CONFLICT, "仅待审核分销商可审核通过");
        }
        long parentId = entity.getParentId() == null ? DistributorTreeConstants.ROOT_PARENT_ID : entity.getParentId();
        String ancestorPath;
        int depth;
        if (parentId > DistributorTreeConstants.ROOT_PARENT_ID) {
            DistributorEntity parent = findParent(tenantId, parentId);
            if (parent == null || (parent.getStatus() != DistributorStatus.ACTIVE
                    && parent.getStatus() != DistributorStatus.FROZEN)) {
                throw new BusinessException(ErrorCode.CONFLICT, "上级分销商不可用，请先处理上级");
            }
            int parentDepth = parent.getDepth() == null ? 0 : parent.getDepth();
            if (parentDepth + 1 > DistributorTreeConstants.MAX_TREE_DEPTH) {
                throw new BusinessException(ErrorCode.DISTRIBUTOR_TREE_DEPTH_EXCEEDED);
            }
            String parentPath = parent.getAncestorPath() == null
                    ? DistributorTreeConstants.ROOT_ANCESTOR_PATH : parent.getAncestorPath();
            ancestorPath = parentPath + parent.getId() + "/";
            depth = parentDepth + 1;
        } else {
            parentId = DistributorTreeConstants.ROOT_PARENT_ID;
            ancestorPath = DistributorTreeConstants.ROOT_ANCESTOR_PATH;
            depth = 0;
        }

        Long tierId = entity.getTierId();
        int tierLevel = entity.getTierLevel() == null ? 0 : entity.getTierLevel();
        if (tierId == null) {
            TierEntity lowestTier = findLowestTier(tenantId);
            if (lowestTier != null) {
                tierId = lowestTier.getId();
                tierLevel = lowestTier.getTierLevel() == null ? 0 : lowestTier.getTierLevel();
            }
        }
        updateDistributor(tenantId, distributorId, new UpdateWrapper<DistributorEntity>()
                .set("status", DistributorStatus.ACTIVE)
                .set("parent_id", parentId)
                .set("ancestor_path", ancestorPath)
                .set("depth", depth)
                .set("tier_id", tierId)
                .set("tier_level", tierLevel));
        entity.setStatus(DistributorStatus.ACTIVE);
        entity.setParentId(parentId);
        entity.setAncestorPath(ancestorPath);
        entity.setDepth(depth);
        entity.setTierId(tierId);
        entity.setTierLevel(tierLevel);

        if (parentId > DistributorTreeConstants.ROOT_PARENT_ID) {
            incrementParentDirectActiveCount(tenantId, parentId);
        }
        publishDistributorActivated(tenantId, distributorId);
        audit(tenantId, operatorId, ACTION_APPROVE, String.valueOf(distributorId), RESULT_SUCCESS, clientIp,
                "status=PENDING->ACTIVE,parentId=" + parentId + ",tierId=" + tierId);
        return toDetail(entity);
    }

    @Transactional
    public DistributorDetailView reject(long distributorId, RejectDistributorCommand command,
                                        long operatorId, String clientIp) {
        if (command == null || !notBlank(command.reason())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "拒绝原因不能为空");
        }
        long tenantId = TenantContext.requireTenantId();
        DistributorEntity entity = requireDistributor(tenantId, distributorId);
        if (entity.getStatus() != DistributorStatus.PENDING) {
            throw new BusinessException(ErrorCode.CONFLICT, "仅待审核分销商可拒绝");
        }
        String extraJson = serializeRejectReason(command.reason().trim());
        updateDistributor(tenantId, distributorId, new UpdateWrapper<DistributorEntity>()
                .set("status", DistributorStatus.REJECTED)
                .set("extra_json", extraJson));
        entity.setStatus(DistributorStatus.REJECTED);
        entity.setExtraJson(extraJson);
        audit(tenantId, operatorId, ACTION_REJECT, String.valueOf(distributorId), RESULT_SUCCESS, clientIp,
                "status=PENDING->REJECTED");
        return toDetail(entity);
    }

    @Transactional
    public DistributorDetailView freeze(long distributorId, String reason, long operatorId, String clientIp) {
        long tenantId = TenantContext.requireTenantId();
        DistributorEntity entity = requireDistributor(tenantId, distributorId);
        if (entity.getStatus() != DistributorStatus.ACTIVE) {
            throw new BusinessException(ErrorCode.CONFLICT, "仅正常状态分销商可冻结");
        }
        updateDistributor(tenantId, distributorId, new UpdateWrapper<DistributorEntity>()
                .set("status", DistributorStatus.FROZEN));
        entity.setStatus(DistributorStatus.FROZEN);

        long parentId = entity.getParentId() == null ? DistributorTreeConstants.ROOT_PARENT_ID : entity.getParentId();
        if (parentId > DistributorTreeConstants.ROOT_PARENT_ID) {
            distributorMapper.update(null, new UpdateWrapper<DistributorEntity>()
                    .eq("tenant_id", tenantId)
                    .eq("id", parentId)
                    .isNull("deleted_at")
                    .setSql("direct_active_count = CASE WHEN direct_active_count > 0 "
                            + "THEN direct_active_count - 1 ELSE 0 END"));
        }
        authSessionFacade.kickout(distributorId);
        audit(tenantId, operatorId, ACTION_FREEZE, String.valueOf(distributorId), RESULT_SUCCESS, clientIp,
                "status=ACTIVE->FROZEN" + reasonSuffix(reason));
        return toDetail(entity);
    }

    @Transactional
    public DistributorDetailView unfreeze(long distributorId, String reason, long operatorId, String clientIp) {
        long tenantId = TenantContext.requireTenantId();
        DistributorEntity entity = requireDistributor(tenantId, distributorId);
        if (entity.getStatus() != DistributorStatus.FROZEN) {
            throw new BusinessException(ErrorCode.CONFLICT, "仅冻结状态分销商可解冻");
        }
        updateDistributor(tenantId, distributorId, new UpdateWrapper<DistributorEntity>()
                .set("status", DistributorStatus.ACTIVE));
        entity.setStatus(DistributorStatus.ACTIVE);

        long parentId = entity.getParentId() == null ? DistributorTreeConstants.ROOT_PARENT_ID : entity.getParentId();
        if (parentId > DistributorTreeConstants.ROOT_PARENT_ID) {
            incrementParentDirectActiveCount(tenantId, parentId);
        }
        audit(tenantId, operatorId, ACTION_UNFREEZE, String.valueOf(distributorId), RESULT_SUCCESS, clientIp,
                "status=FROZEN->ACTIVE" + reasonSuffix(reason));
        return toDetail(entity);
    }

    @Transactional
    public DistributorDetailView adjustTier(long distributorId, AdjustTierCommand command,
                                            long operatorId, String clientIp) {
        if (command == null || command.targetTierId() == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "目标等级不能为空");
        }
        long tenantId = TenantContext.requireTenantId();
        DistributorEntity entity = requireDistributor(tenantId, distributorId);
        if (entity.getStatus() != DistributorStatus.ACTIVE && entity.getStatus() != DistributorStatus.FROZEN) {
            throw new BusinessException(ErrorCode.CONFLICT, "仅正常或冻结状态分销商可人工调级");
        }
        TierEntity targetTier = requireTier(tenantId, command.targetTierId());
        Long oldTierId = entity.getTierId();
        int targetLevel = targetTier.getTierLevel() == null ? 0 : targetTier.getTierLevel();
        updateDistributor(tenantId, distributorId, new UpdateWrapper<DistributorEntity>()
                .set("tier_id", targetTier.getId())
                .set("tier_level", targetLevel));
        entity.setTierId(targetTier.getId());
        entity.setTierLevel(targetLevel);

        TierChangeLogEntity log = new TierChangeLogEntity();
        log.setTenantId(tenantId);
        log.setDistributorId(distributorId);
        log.setOldTierId(oldTierId);
        log.setNewTierId(targetTier.getId());
        log.setChangeType(TierChangeType.MANUAL_ADJUST);
        log.setReason(trimToNull(command.reason()));
        log.setOperatorId(operatorId);
        tierChangeLogMapper.insert(log);

        audit(tenantId, operatorId, ACTION_TIER_ADJUST, String.valueOf(distributorId), RESULT_SUCCESS, clientIp,
                "tier=" + oldTierId + "->" + targetTier.getId());
        return toDetail(entity);
    }

    @Transactional
    public void resetPassword(long distributorId, ResetDistributorPasswordCommand command,
                              long operatorId, String clientIp) {
        if (command == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "重置密码命令不能为空");
        }
        PasswordPolicy.validate(command.newPassword());
        long tenantId = TenantContext.requireTenantId();
        DistributorEntity entity = requireDistributor(tenantId, distributorId);
        if (entity.getStatus() == DistributorStatus.TERMINATED) {
            throw new BusinessException(ErrorCode.CONFLICT, "已清退分销商不可重置密码");
        }
        String encoded = passwordService.encode(command.newPassword());
        updateDistributor(tenantId, distributorId, new UpdateWrapper<DistributorEntity>()
                .set("password_hash", encoded));
        authSessionFacade.kickout(distributorId);
        audit(tenantId, operatorId, ACTION_PASSWORD_RESET, String.valueOf(distributorId), RESULT_SUCCESS, clientIp,
                "password reset");
    }

    public List<TierChangeLogView> listTierChangeLogs(long distributorId) {
        long tenantId = TenantContext.requireTenantId();
        List<TierChangeLogEntity> logs = tierChangeLogMapper.selectList(new QueryWrapper<TierChangeLogEntity>()
                .eq("tenant_id", tenantId)
                .eq("distributor_id", distributorId)
                .orderByDesc("created_at")
                .orderByDesc("id"));
        if (logs == null) {
            return List.of();
        }
        return logs.stream().map(TenantDistributorService::toTierChangeLogView).toList();
    }

    public List<ReparentLogView> listReparentLogs(long distributorId) {
        long tenantId = TenantContext.requireTenantId();
        List<ReparentLogEntity> logs = reparentLogMapper.selectList(new QueryWrapper<ReparentLogEntity>()
                .eq("tenant_id", tenantId)
                .eq("distributor_id", distributorId)
                .orderByDesc("created_at")
                .orderByDesc("id"));
        if (logs == null) {
            return List.of();
        }
        return logs.stream().map(TenantDistributorService::toReparentLogView).toList();
    }

    private DistributorEntity requireDistributor(long tenantId, long distributorId) {
        DistributorEntity entity = distributorMapper.selectOne(new QueryWrapper<DistributorEntity>()
                .eq("tenant_id", tenantId)
                .eq("id", distributorId)
                .isNull("deleted_at"));
        if (entity == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "分销商不存在");
        }
        return entity;
    }

    private DistributorEntity findParent(long tenantId, long parentId) {
        return distributorMapper.selectOne(new QueryWrapper<DistributorEntity>()
                .eq("tenant_id", tenantId)
                .eq("id", parentId)
                .isNull("deleted_at"));
    }

    private DistributorEntity requireActiveOrFrozenParent(long tenantId, long parentId) {
        DistributorEntity parent = findParent(tenantId, parentId);
        if (parent == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "上级分销商不存在");
        }
        if (parent.getStatus() != DistributorStatus.ACTIVE && parent.getStatus() != DistributorStatus.FROZEN) {
            throw new BusinessException(ErrorCode.CONFLICT, "上级分销商状态不可用");
        }
        return parent;
    }

    private TierEntity requireTier(long tenantId, long tierId) {
        TierEntity tier = tierMapper.selectOne(new QueryWrapper<TierEntity>()
                .eq("tenant_id", tenantId)
                .eq("id", tierId)
                .isNull("deleted_at"));
        if (tier == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "等级不存在");
        }
        return tier;
    }

    private TierEntity findLowestTier(long tenantId) {
        return tierMapper.selectOne(new QueryWrapper<TierEntity>()
                .eq("tenant_id", tenantId)
                .isNull("deleted_at")
                .orderByAsc("tier_level")
                .orderByAsc("id")
                .last("LIMIT 1"));
    }

    private void updateDistributor(long tenantId, long distributorId,
                                               UpdateWrapper<DistributorEntity> wrapper) {
        wrapper.eq("tenant_id", tenantId)
                .eq("id", distributorId)
                .isNull("deleted_at");
        distributorMapper.update(null, wrapper);
    }

    private void incrementParentDirectActiveCount(long tenantId, long parentId) {
        distributorMapper.update(null, new UpdateWrapper<DistributorEntity>()
                .eq("tenant_id", tenantId)
                .eq("id", parentId)
                .isNull("deleted_at")
                .setSql("direct_active_count = direct_active_count + 1"));
    }

    private String generateUniqueDistributorNo(long tenantId) {
        for (int i = 0; i < CODE_GENERATE_MAX_ATTEMPTS; i++) {
            String candidate = DistributorCodeGenerator.generateDistributorNo();
            Long count = distributorMapper.selectCount(new QueryWrapper<DistributorEntity>()
                    .eq("tenant_id", tenantId)
                    .eq("distributor_no", candidate)
                    .isNull("deleted_at"));
            if (count == null || count == 0) {
                return candidate;
            }
        }
        throw new BusinessException(ErrorCode.INTERNAL_ERROR, "生成分销商编号失败");
    }

    private String generateUniqueInviteCode(long tenantId) {
        for (int i = 0; i < CODE_GENERATE_MAX_ATTEMPTS; i++) {
            String candidate = DistributorCodeGenerator.generateInviteCode();
            Long count = distributorMapper.selectCount(new QueryWrapper<DistributorEntity>()
                    .eq("tenant_id", tenantId)
                    .eq("invite_code", candidate)
                    .isNull("deleted_at"));
            if (count == null || count == 0) {
                return candidate;
            }
        }
        throw new BusinessException(ErrorCode.INTERNAL_ERROR, "生成邀请码失败");
    }

    private void publishDistributorActivated(long tenantId, long distributorId) {
        OutboxEventPublisher publisher = outboxEventPublisherProvider.getIfAvailable();
        if (publisher == null) {
            return;
        }
        OutboxEvent event = new OutboxEvent();
        event.setTenantId(tenantId);
        event.setAggregateType(AGGREGATE_TYPE_DISTRIBUTOR);
        event.setAggregateId(distributorId);
        event.setEventType(EVENT_TYPE_ACTIVATED);
        event.setPayloadJson(serializeActivatedPayload(tenantId, distributorId));
        event.setStatus(OutboxEvent.Status.NEW);
        event.setRetryCount(0);
        LocalDateTime now = LocalDateTime.now();
        event.setCreatedAt(now);
        event.setUpdatedAt(now);
        publisher.publish(event);
    }

    private String serializeActivatedPayload(long tenantId, long distributorId) {
        try {
            return objectMapper.writeValueAsString(Map.of(
                    "tenant_id", tenantId,
                    "distributor_id", distributorId));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("DistributorActivated 事件序列化失败", e);
        }
    }

    private String serializeRejectReason(String reason) {
        try {
            return objectMapper.writeValueAsString(Map.of("rejectReason", reason));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("拒绝原因序列化失败", e);
        }
    }

    private static void audit(long tenantId, long operatorId, String action, String targetId,
                              String result, String clientIp, String detail) {
        SecurityAuditLogger.log(new SecurityAuditEvent(
                null, CHANNEL_TENANT, tenantId, operatorId, action, TARGET_DISTRIBUTOR, targetId,
                result, clientIp, detail));
    }

    private static DistributorSummaryView toSummary(DistributorEntity entity) {
        return new DistributorSummaryView(
                entity.getId(),
                entity.getDistributorNo(),
                entity.getInviteCode(),
                entity.getMobileMasked(),
                entity.getNickname(),
                entity.getParentId(),
                entity.getDepth(),
                entity.getTierId(),
                entity.getTierLevel(),
                entity.getStatus(),
                entity.getDirectActiveCount(),
                entity.getCreatedAt());
    }

    private static DistributorDetailView toDetail(DistributorEntity entity) {
        return new DistributorDetailView(
                entity.getId(),
                entity.getDistributorNo(),
                entity.getInviteCode(),
                entity.getMobileMasked(),
                entity.getNickname(),
                entity.getParentId(),
                entity.getAncestorPath(),
                entity.getDepth(),
                entity.getTierId(),
                entity.getTierLevel(),
                entity.getStatus(),
                entity.getSettledSalesAmount(),
                entity.getSettledOrderCount(),
                entity.getDirectActiveCount(),
                entity.getCreatedAt(),
                entity.getUpdatedAt());
    }

    private static TierChangeLogView toTierChangeLogView(TierChangeLogEntity entity) {
        return new TierChangeLogView(
                entity.getId(),
                entity.getDistributorId(),
                entity.getOldTierId(),
                entity.getNewTierId(),
                entity.getChangeType(),
                entity.getTriggerOrderId(),
                entity.getReason(),
                entity.getOperatorId(),
                entity.getCreatedAt());
    }

    private static ReparentLogView toReparentLogView(ReparentLogEntity entity) {
        return new ReparentLogView(
                entity.getId(),
                entity.getDistributorId(),
                entity.getOldParentId(),
                entity.getNewParentId(),
                entity.getOldAncestorPath(),
                entity.getNewAncestorPath(),
                entity.getAffectedSubtreeCount(),
                entity.getReason(),
                entity.getOperatorId(),
                entity.getCreatedAt());
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }

    private static String trim(String value) {
        return value == null ? null : value.trim();
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String reasonSuffix(String reason) {
        String trimmed = trimToNull(reason);
        return trimmed == null ? "" : ",reason=" + trimmed;
    }
}
