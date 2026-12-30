package com.ld.dms.assistant.prompt;

import com.cxl.ai.copilot.assistant.knowledge.KnowledgeModels;
import com.cxl.ai.copilot.assistant.prompt.SuggestionProvider;
import com.cxl.ai.copilot.core.principal.PrincipalContext;

import java.util.ArrayList;
import java.util.List;

/**
 * 按 TENANT / PLATFORM 通道与当前页面路由返回 DMS 高频业务推荐问题。
 */
public class DmsSuggestionProvider implements SuggestionProvider {

    private static final String AUDIENCE_PLATFORM = "PLATFORM";

    @Override
    public List<String> suggestedQuestions(PrincipalContext principal, String currentPath,
                                           List<KnowledgeModels.Route> permittedRoutes) {
        String path = currentPath == null ? "" : currentPath.trim();
        boolean platform = principal != null && AUDIENCE_PLATFORM.equals(principal.audience());
        List<String> questions = new ArrayList<>();
        if (platform) {
            platformQuestions(path, questions);
        } else {
            tenantQuestions(path, questions);
        }
        List<String> extras = platform
                ? List.of("停用租户会产生什么影响？", "怎么重置租户管理员密码？", "怎么开通一个新租户？")
                : List.of("清退分销商前需要满足哪些前置条件？", "怎么试算分润规则的效果？", "提现申请审批通过后怎么打款？");
        for (String extra : extras) {
            if (questions.size() < 5 && !questions.contains(extra)) {
                questions.add(extra);
            }
        }
        return questions.stream().limit(5).toList();
    }

    private static void platformQuestions(String path, List<String> questions) {
        if (path.startsWith("/platform/tenants")) {
            questions.addAll(List.of(
                    "怎么开通一个新租户？",
                    "停用租户会产生什么影响？",
                    "怎么重置租户管理员密码？",
                    "怎么强制踢出某个租户的全部账号？"
            ));
        } else if (path.startsWith("/platform/admins")) {
            questions.addAll(List.of(
                    "怎么新增平台超级管理员？",
                    "平台超级管理员和租户运营账号有什么区别？",
                    "平台端和租户端的登录通道是如何隔离的？"
            ));
        } else {
            questions.addAll(List.of(
                    "怎么开通一个新租户？",
                    "停用租户会产生什么影响？",
                    "怎么重置租户管理员密码？",
                    "怎么新增平台超级管理员？"
            ));
        }
    }

    private static void tenantQuestions(String path, List<String> questions) {
        if (path.startsWith("/tenant/distributors") || path.startsWith("/tenant/distributor-tiers")) {
            questions.addAll(List.of(
                    "分销商入驻审核怎么操作？",
                    "怎么调整分销商的上级（移线）？",
                    "清退分销商前需要满足哪些前置条件？",
                    "分销商等级如何自动晋升或人工调级？"
            ));
        } else if (path.startsWith("/tenant/orders") || path.startsWith("/tenant/order-items")
                || path.startsWith("/tenant/reverse-orders")) {
            questions.addAll(List.of(
                    "分销订单的归因快照在什么时候固化？",
                    "确认收货后的售后期是怎么计算的？",
                    "逆向订单会如何影响分润和结算？"
            ));
        } else if (path.startsWith("/tenant/commission")) {
            questions.addAll(List.of(
                    "分润规则中 SKU 覆盖和类目覆盖哪个优先？",
                    "怎么试算分润规则的效果？",
                    "等级极差和自购返佣是怎么计算的？",
                    "分润冲正什么时候产生？"
            ));
        } else if (path.startsWith("/tenant/settlement")) {
            questions.addAll(List.of(
                    "结算账户的可提现余额和冻结余额有什么区别？",
                    "存在待抵扣欠款时为什么不能提现？",
                    "提现申请审批通过后怎么打款？",
                    "打款执行单失败后怎么重试？"
            ));
        } else if (path.startsWith("/tenant/system")) {
            questions.addAll(List.of(
                    "怎么给租户运营账号分配角色和权限点？",
                    "售后期天数等业务规则在哪里配置？",
                    "操作日志怎么检索？",
                    "外部智能体委托授权怎么查看和撤销？"
            ));
        } else if (path.startsWith("/tenant/workbench")) {
            questions.addAll(List.of(
                    "工作台上的待处理事项分别代表什么？",
                    "分销商入驻审核怎么操作？",
                    "提现申请审批在哪里处理？",
                    "逆向订单处理中为什么结算会挂起？"
            ));
        } else {
            questions.addAll(List.of(
                    "分销商入驻审核怎么操作？",
                    "怎么调整分销商的上级（移线）？",
                    "确认收货后的售后期是怎么计算的？",
                    "分润规则覆盖优先级是怎样的？",
                    "存在待抵扣欠款时为什么不能提现？"
            ));
        }
    }
}
