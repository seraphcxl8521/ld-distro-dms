package com.ld.dms.distributor.application.tree;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.ld.dms.common.audit.SecurityAuditEvent;
import com.ld.dms.common.audit.SecurityAuditLogger;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.distributor.api.DistributorTerminationGuard;
import com.ld.dms.distributor.domain.DistributorEntity;
import com.ld.dms.distributor.domain.DistributorStatus;
import com.ld.dms.distributor.domain.DistributorTreeConstants;
import com.ld.dms.distributor.domain.ReparentLogEntity;
import com.ld.dms.distributor.infrastructure.mapper.DistributorMapper;
import com.ld.dms.distributor.infrastructure.mapper.ReparentLogMapper;
import com.ld.dms.tenant.api.DistributorAuthSessionFacade;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 分销商关系树治理服务：租户级分布式锁保护下的移线、清退子树上移与子树查询，
 * 保证物化路径、depth 与 direct_active_count 强一致。
 */
@Service
public class DistributorTreeService {

    private static final String TARGET_DISTRIBUTOR = "DISTRIBUTOR";
    private static final String RESULT_SUCCESS = "SUCCESS";
    private static final String ACTION_REPARENT = "DISTRIBUTOR_REPARENT";
    private static final String ACTION_TERMINATE = "DISTRIBUTOR_TERMINATE";
    private static final String TERMINATE_MOVE_REASON_PREFIX = "上级分销商清退自动上移: ";
    private static final String CHANNEL_TENANT = "tenant";

    private final DistributorMapper distributorMapper;
    private final ReparentLogMapper reparentLogMapper;
    private final TreeLockExecutor treeLockExecutor;
    private final DistributorAuthSessionFacade authSessionFacade;
    private final ObjectProvider<DistributorTerminationGuard> terminationGuardProvider;

    public DistributorTreeService(DistributorMapper distributorMapper,
                                  ReparentLogMapper reparentLogMapper,
                                  TreeLockExecutor treeLockExecutor,
                                  DistributorAuthSessionFacade authSessionFacade,
                                  ObjectProvider<DistributorTerminationGuard> terminationGuardProvider) {
        this.distributorMapper = distributorMapper;
        this.reparentLogMapper = reparentLogMapper;
        this.treeLockExecutor = treeLockExecutor;
        this.authSessionFacade = authSessionFacade;
        this.terminationGuardProvider = terminationGuardProvider;
    }

    public ReparentResultView reparent(long distributorId, ReparentCommand command, long operatorId, String clientIp) {
        if (command == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "移线命令不能为空");
        }
        long tenantId = TenantContext.requireTenantId();
        return treeLockExecutor.executeWithTenantLock(tenantId, () ->
                doReparent(tenantId, distributorId, command, operatorId, clientIp));
    }

    public TerminateResultView terminate(long distributorId, TerminateDistributorCommand command, long operatorId, String clientIp) {
        if (command == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "清退命令不能为空");
        }
        long tenantId = TenantContext.requireTenantId();
        DistributorTerminationGuard guard = terminationGuardProvider.getIfAvailable();
        if (guard != null) {
            guard.checkCanTerminate(tenantId, distributorId, command.forceClearanceConfirmed());
        } else if (!command.forceClearanceConfirmed()) {
            throw new BusinessException(ErrorCode.UNPROCESSABLE_ENTITY, "清退前置守卫未就绪，须携带人工核销确认标记");
        }
        TerminateResultView result = treeLockExecutor.executeWithTenantLock(tenantId, () ->
                doTerminate(tenantId, distributorId, command, operatorId, clientIp));
        // 事务已提交、锁已释放后再踢下线并写审计，避免回滚时误踢与写入虚假成功审计
        authSessionFacade.kickout(distributorId);
        audit(tenantId, operatorId, ACTION_TERMINATE, String.valueOf(distributorId), clientIp,
                "targetParentId=" + result.promotedToParentId()
                        + ",promotedChildCount=" + result.promotedChildCount());
        return result;
    }

    public List<SubtreeNodeView> listSubtree(long distributorId, Integer maxRelativeDepth) {
        if (maxRelativeDepth != null && maxRelativeDepth < 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "maxRelativeDepth 不能为负数");
        }
        long tenantId = TenantContext.requireTenantId();
        DistributorEntity root = requireNode(tenantId, distributorId);
        String subtreePrefix = root.getAncestorPath() + distributorId + "/";
        List<DistributorEntity> descendants = selectLiveDescendants(tenantId, subtreePrefix);
        int relativeLimit = maxRelativeDepth == null ? Integer.MAX_VALUE : maxRelativeDepth;
        return descendants.stream()
                .filter(node -> node.getDepth() - root.getDepth() <= relativeLimit)
                .map(node -> new SubtreeNodeView(
                        node.getId(),
                        node.getDistributorNo(),
                        node.getNickname(),
                        node.getMobileMasked(),
                        node.getParentId(),
                        node.getDepth(),
                        node.getTierId(),
                        node.getTierLevel(),
                        node.getStatus(),
                        node.getDirectActiveCount() == null ? 0 : node.getDirectActiveCount()))
                .toList();
    }

    private ReparentResultView doReparent(long tenantId, long distributorId, ReparentCommand command,
                                          long operatorId, String clientIp) {
        long newParentId = command.newParentId();
        DistributorEntity node = requireNode(tenantId, distributorId);
        if (!isMovable(node.getStatus())) {
            throw new BusinessException(ErrorCode.CONFLICT, "仅允许 ACTIVE 或 FROZEN 分销商移线");
        }
        long oldParentId = parentIdOf(node);
        if (newParentId == oldParentId) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "目标上级与当前上级相同，无需移线");
        }
        if (newParentId == distributorId) {
            throw new BusinessException(ErrorCode.DISTRIBUTOR_TREE_CYCLE);
        }
        DistributorEntity newParent = null;
        if (newParentId != DistributorTreeConstants.ROOT_PARENT_ID) {
            if (newParentId < DistributorTreeConstants.ROOT_PARENT_ID) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "新上级 ID 非法");
            }
            newParent = requireNode(tenantId, newParentId);
            if (!isMovable(newParent.getStatus())) {
                throw new BusinessException(ErrorCode.CONFLICT, "新上级必须为 ACTIVE 或 FROZEN 分销商");
            }
            String pathContainingNode = "/" + distributorId + "/";
            if (newParent.getAncestorPath() != null && newParent.getAncestorPath().contains(pathContainingNode)) {
                throw new BusinessException(ErrorCode.DISTRIBUTOR_TREE_CYCLE);
            }
        }

        String oldAncestorPath = node.getAncestorPath();
        int oldDepth = node.getDepth();
        String oldChildPrefix = oldAncestorPath + distributorId + "/";
        List<DistributorEntity> descendants = selectLiveDescendants(tenantId, oldChildPrefix);
        String newAncestorPath = newParentId == DistributorTreeConstants.ROOT_PARENT_ID
                ? DistributorTreeConstants.ROOT_ANCESTOR_PATH
                : newParent.getAncestorPath() + newParentId + "/";
        int newDepth = newParentId == DistributorTreeConstants.ROOT_PARENT_ID
                ? 0
                : newParent.getDepth() + 1;
        assertWithinMaxDepth(newDepth, descendants, oldDepth);

        int depthDelta = newDepth - oldDepth;
        String newChildPrefix = newAncestorPath + distributorId + "/";
        updateNodeLocation(tenantId, distributorId, newParentId, newAncestorPath, newDepth);
        for (DistributorEntity descendant : descendants) {
            String oldDescendantPath = descendant.getAncestorPath();
            String newDescendantPath = newChildPrefix + oldDescendantPath.substring(oldChildPrefix.length());
            updateNodeLocation(tenantId, descendant.getId(), descendant.getParentId(),
                    newDescendantPath, descendant.getDepth() + depthDelta);
        }
        if (node.getStatus() == DistributorStatus.ACTIVE) {
            adjustDirectActiveCount(tenantId, oldParentId, -1);
            adjustDirectActiveCount(tenantId, newParentId, 1);
        }

        int affectedSubtreeCount = descendants.size() + 1;
        ReparentLogEntity log = new ReparentLogEntity();
        log.setTenantId(tenantId);
        log.setDistributorId(distributorId);
        log.setOldParentId(oldParentId);
        log.setNewParentId(newParentId);
        log.setOldAncestorPath(oldAncestorPath);
        log.setNewAncestorPath(newAncestorPath);
        log.setAffectedSubtreeCount(affectedSubtreeCount);
        log.setReason(command.reason());
        log.setOperatorId(operatorId);
        reparentLogMapper.insert(log);

        audit(tenantId, operatorId, ACTION_REPARENT, String.valueOf(distributorId), clientIp,
                "oldParentId=" + oldParentId + ",newParentId=" + newParentId
                        + ",affectedSubtreeCount=" + affectedSubtreeCount);
        return new ReparentResultView(distributorId, oldParentId, newParentId,
                oldAncestorPath, newAncestorPath, affectedSubtreeCount);
    }

    private TerminateResultView doTerminate(long tenantId, long distributorId, TerminateDistributorCommand command,
                                            long operatorId, String clientIp) {
        DistributorEntity node = requireNode(tenantId, distributorId);
        DistributorStatus nodeStatus = node.getStatus();
        if (nodeStatus == DistributorStatus.TERMINATED) {
            throw new BusinessException(ErrorCode.CONFLICT, "分销商已清退");
        }
        if (!isMovable(nodeStatus)) {
            throw new BusinessException(ErrorCode.CONFLICT, "仅允许 ACTIVE 或 FROZEN 分销商清退");
        }
        long oldParentId = parentIdOf(node);
        DistributorEntity oldParentCandidate = oldParentId > 0 ? requireNodeOrNull(tenantId, oldParentId) : null;
        DistributorEntity oldParent = oldParentCandidate != null && isMovable(oldParentCandidate.getStatus())
                ? oldParentCandidate
                : null;
        long targetParentId = oldParent != null ? oldParentId : DistributorTreeConstants.ROOT_PARENT_ID;
        String targetAncestorPath = oldParent != null
                ? oldParent.getAncestorPath() + oldParent.getId() + "/"
                : DistributorTreeConstants.ROOT_ANCESTOR_PATH;
        int targetDepth = oldParent != null ? oldParent.getDepth() + 1 : 0;

        List<DistributorEntity> promotedChildren = distributorMapper.selectList(new QueryWrapper<DistributorEntity>()
                .eq("tenant_id", tenantId)
                .eq("parent_id", distributorId)
                .isNull("deleted_at")
                .ne("status", DistributorStatus.TERMINATED.name())
                .orderByAsc("depth", "id"));
        int promotedActiveCount = 0;
        for (DistributorEntity child : promotedChildren) {
            String oldChildPath = child.getAncestorPath();
            int oldChildDepth = child.getDepth();
            String oldDescendantPrefix = oldChildPath + child.getId() + "/";
            String newDescendantPrefix = targetAncestorPath + child.getId() + "/";
            List<DistributorEntity> promotedDescendants = selectLiveDescendants(tenantId, oldDescendantPrefix);
            int depthDelta = targetDepth - oldChildDepth;
            updateNodeLocation(tenantId, child.getId(), targetParentId, targetAncestorPath, targetDepth);
            for (DistributorEntity descendant : promotedDescendants) {
                String newDescendantPath = newDescendantPrefix
                        + descendant.getAncestorPath().substring(oldDescendantPrefix.length());
                updateNodeLocation(tenantId, descendant.getId(), descendant.getParentId(),
                        newDescendantPath, descendant.getDepth() + depthDelta);
            }
            if (child.getStatus() == DistributorStatus.ACTIVE) {
                promotedActiveCount++;
            }
            ReparentLogEntity log = new ReparentLogEntity();
            log.setTenantId(tenantId);
            log.setDistributorId(child.getId());
            log.setOldParentId(distributorId);
            log.setNewParentId(targetParentId);
            log.setOldAncestorPath(oldChildPath);
            log.setNewAncestorPath(targetAncestorPath);
            log.setAffectedSubtreeCount(promotedDescendants.size() + 1);
            log.setReason(TERMINATE_MOVE_REASON_PREFIX + (command.reason() == null ? "" : command.reason()));
            log.setOperatorId(operatorId);
            reparentLogMapper.insert(log);
        }

        if (oldParent != null) {
            int delta = (nodeStatus == DistributorStatus.ACTIVE ? -1 : 0) + promotedActiveCount;
            adjustDirectActiveCount(tenantId, oldParentId, delta);
        }
        updateTerminated(tenantId, distributorId);
        return new TerminateResultView(distributorId, promotedChildren.size(), targetParentId);
    }

    private DistributorEntity requireNode(long tenantId, long distributorId) {
        DistributorEntity node = requireNodeOrNull(tenantId, distributorId);
        if (node == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "分销商不存在");
        }
        return node;
    }

    private DistributorEntity requireNodeOrNull(long tenantId, long distributorId) {
        return distributorMapper.selectOne(new QueryWrapper<DistributorEntity>()
                .eq("tenant_id", tenantId)
                .eq("id", distributorId)
                .isNull("deleted_at"));
    }

    private List<DistributorEntity> selectLiveDescendants(long tenantId, String pathPrefix) {
        // 前缀匹配仅作为索引粗筛，精确前缀由下方 startsWith 过滤，避免 LIKE 通配符误判
        List<DistributorEntity> rows = distributorMapper.selectList(new QueryWrapper<DistributorEntity>()
                .eq("tenant_id", tenantId)
                .likeRight("ancestor_path", pathPrefix)
                .isNull("deleted_at")
                .ne("status", DistributorStatus.TERMINATED.name())
                .orderByAsc("depth", "id"));
        return rows == null ? List.of()
                : rows.stream().filter(row -> row.getAncestorPath() != null && row.getAncestorPath().startsWith(pathPrefix)).toList();
    }

    private void assertWithinMaxDepth(int newDepth, List<DistributorEntity> descendants, int oldDepth) {
        if (newDepth > DistributorTreeConstants.MAX_TREE_DEPTH) {
            throw new BusinessException(ErrorCode.DISTRIBUTOR_TREE_DEPTH_EXCEEDED);
        }
        for (DistributorEntity descendant : descendants) {
            int relativeDepth = descendant.getDepth() - oldDepth;
            if (newDepth + relativeDepth > DistributorTreeConstants.MAX_TREE_DEPTH) {
                throw new BusinessException(ErrorCode.DISTRIBUTOR_TREE_DEPTH_EXCEEDED);
            }
        }
    }

    private boolean isMovable(DistributorStatus status) {
        return status == DistributorStatus.ACTIVE || status == DistributorStatus.FROZEN;
    }

    private long parentIdOf(DistributorEntity node) {
        return node.getParentId() == null ? DistributorTreeConstants.ROOT_PARENT_ID : node.getParentId();
    }

    private void updateNodeLocation(long tenantId, long nodeId, long parentId, String ancestorPath, int depth) {
        distributorMapper.update(null, new UpdateWrapper<DistributorEntity>()
                .eq("tenant_id", tenantId)
                .eq("id", nodeId)
                .isNull("deleted_at")
                .set("parent_id", parentId)
                .set("ancestor_path", ancestorPath)
                .set("depth", depth));
    }

    private void updateTerminated(long tenantId, long distributorId) {
        distributorMapper.update(null, new UpdateWrapper<DistributorEntity>()
                .eq("tenant_id", tenantId)
                .eq("id", distributorId)
                .isNull("deleted_at")
                .set("status", DistributorStatus.TERMINATED.name())
                .set("direct_active_count", 0));
    }

    private void adjustDirectActiveCount(long tenantId, long parentId, int delta) {
        if (parentId <= DistributorTreeConstants.ROOT_PARENT_ID || delta == 0) {
            return;
        }
        // {0} 由 MyBatis-Plus 绑定为 #{} 参数；GREATEST 兜底防止计数被扣成负数
        distributorMapper.update(null, new UpdateWrapper<DistributorEntity>()
                .eq("tenant_id", tenantId)
                .eq("id", parentId)
                .isNull("deleted_at")
                .setSql("direct_active_count = GREATEST(direct_active_count + {0}, 0)", delta));
    }

    private void audit(long tenantId, long operatorId, String action, String targetId,
                       String clientIp, String detail) {
        SecurityAuditLogger.log(new SecurityAuditEvent(
                null, CHANNEL_TENANT, tenantId, operatorId, action, TARGET_DISTRIBUTOR, targetId,
                RESULT_SUCCESS, clientIp, detail));
    }
}
