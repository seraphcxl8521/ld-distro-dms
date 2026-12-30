package com.ld.dms.distributor.api;

import com.ld.dms.common.page.PageResult;
import com.ld.dms.distributor.domain.DistributorStatus;
import com.ld.dms.distributor.domain.TierChangeType;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 分销商只读查询 Facade：供下游只读工具跨模块调用，所有方法显式传入租户并强制租户隔离，
 * 仅返回脱敏手机号，绝不暴露明文或密文 PII，也不提供任何写操作或解密入口。
 */
public interface DistributorReadFacade {

    /** 单页上限，防止只读工具一次拉取过量数据。 */
    int MAX_PAGE_SIZE = 50;

    PageResult<DistributorSummary> searchDistributors(long tenantId, DistributorSearchQuery query);

    DistributorDetail getDistributorDetail(long tenantId, long distributorId);

    List<TierChangeLog> listTierChangeLogs(long tenantId, long distributorId);

    List<ReparentLog> listReparentLogs(long tenantId, long distributorId);

    /**
     * 查询指定分销商的归因链（本人 level=0，随后由近到远依次为上级 level=1..n）与下级团队子树（不含本人）。
     * maxRelativeDepth 为空表示不限相对层级。
     */
    DistributorTree getDistributorTree(long tenantId, long distributorId, Integer maxRelativeDepth);

    long countPendingDistributors(long tenantId);

    /**
     * 分销商分页检索条件：status/tierId/keyword（nickname 或 distributorNo 模糊匹配），pageNo 默认 1，pageSize 默认 20 且上限 50。
     */
    record DistributorSearchQuery(DistributorStatus status,
                                  Long tierId,
                                  String keyword,
                                  Integer pageNo,
                                  Integer pageSize) {
    }

    record DistributorSummary(long id,
                              String distributorNo,
                              String inviteCode,
                              String mobileMasked,
                              String nickname,
                              Long parentId,
                              Integer depth,
                              Long tierId,
                              Integer tierLevel,
                              DistributorStatus status,
                              Integer directActiveCount,
                              LocalDateTime createdAt) {
    }

    record DistributorDetail(long id,
                             String distributorNo,
                             String inviteCode,
                             String mobileMasked,
                             String nickname,
                             Long parentId,
                             String ancestorPath,
                             Integer depth,
                             Long tierId,
                             Integer tierLevel,
                             DistributorStatus status,
                             Long settledSalesAmount,
                             Integer settledOrderCount,
                             Integer directActiveCount,
                             LocalDateTime createdAt,
                             LocalDateTime updatedAt) {
    }

    record TierChangeLog(long id,
                         long distributorId,
                         Long oldTierId,
                         Long newTierId,
                         TierChangeType changeType,
                         Long triggerOrderId,
                         String reason,
                         Long operatorId,
                         LocalDateTime createdAt) {
    }

    record ReparentLog(long id,
                       long distributorId,
                       Long oldParentId,
                       Long newParentId,
                       String oldAncestorPath,
                       String newAncestorPath,
                       Integer affectedSubtreeCount,
                       String reason,
                       Long operatorId,
                       LocalDateTime createdAt) {
    }

    record AttributionNode(long distributorId,
                           int level,
                           String distributorNo,
                           String nickname,
                           String mobileMasked,
                           Long tierId,
                           int tierLevel,
                           DistributorStatus status) {
    }

    record SubtreeNode(long id,
                       String distributorNo,
                       String nickname,
                       String mobileMasked,
                       long parentId,
                       int depth,
                       Long tierId,
                       int tierLevel,
                       DistributorStatus status,
                       int directActiveCount) {
    }

    record DistributorTree(List<AttributionNode> attributionChain, List<SubtreeNode> subtree) {

        public DistributorTree {
            attributionChain = attributionChain == null ? List.of() : List.copyOf(attributionChain);
            subtree = subtree == null ? List.of() : List.copyOf(subtree);
        }
    }
}
