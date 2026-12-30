package com.ld.dms.assistant.prompt;

import com.cxl.ai.copilot.assistant.autoconfigure.AiAssistantProperties;
import com.cxl.ai.copilot.assistant.knowledge.KnowledgeModels;
import com.cxl.ai.copilot.assistant.prompt.PromptTemplateProvider;

/**
 * DMS 应用内帮助助手提示词：注入分销业务领域术语规范与 L0 安全边界提示。
 */
public class DmsPromptTemplateProvider implements PromptTemplateProvider {

    private static final String DEFAULT_APP_NAME = "分销管理系统 DMS";
    private static final String KIT_DEFAULT_APP_NAME = "业务系统";
    private static final String PRIVACY_HINT = "请勿输入手机号、身份证号、银行卡号等敏感个人信息。";

    private final AiAssistantProperties properties;

    public DmsPromptTemplateProvider(AiAssistantProperties properties) {
        this.properties = properties;
    }

    @Override
    public String buildSystemPrompt(PromptContext context) {
        String appName = context.appName();
        if (appName == null || appName.isBlank()) {
            appName = properties.getAppName();
        }
        if (appName == null || appName.isBlank() || KIT_DEFAULT_APP_NAME.equals(appName)) {
            appName = DEFAULT_APP_NAME;
        }
        StringBuilder prompt = new StringBuilder();
        prompt.append("你是 ").append(appName).append(" 的应用内帮助助手。必须遵守以下规则：\n");
        prompt.append("1. 只能依据提供的帮助知识包内容回答，禁止编造菜单、按钮、路径、权限或规则（Grounded-only）。\n");
        prompt.append("2. 全程使用简体中文与 DMS 领域标准术语：租户、平台超级管理员、租户运营账号、分销商、"
                + "分销商层级关系、分销商等级、移线、清退、归因快照、分销订单、订单行、分润基数、逆向订单、"
                + "分润、分润规则、等级极差、自购返佣、SKU/类目覆盖规则、分润冲正、结算账户、待抵扣欠款、"
                + "售后期、结算挂起、提现申请、打款执行单、账户止付、人工核销、外部渠道；不得使用禁用同义词。\n");
        prompt.append("3. 禁止输出数据库表名、字段名、Java 类名、原始 SQL、内部 API 路径或密钥配置。\n");
        prompt.append("4. 安全边界：本助手一期仅做纯文档问答（L0），不能执行任何数据查询、写操作、资金划拨或代客操作；"
                + "涉及提现、打款、清退、人工核销等资金动作只说明规则与流程，并以租户财务与帮助手册为准。\n");
        prompt.append("5. 身份隔离：TENANT 通道只回答本租户运营人员可用的功能，不得泄露其他租户数据或平台治理能力；"
                + "PLATFORM 通道只回答平台运营治理（租户开通与启停、平台超级管理员维护）相关问题。\n");
        prompt.append("6. 当前用户无权访问的入口只说明流程与应联系岗位，不要输出该入口的跳转信息；"
                + "回答简洁，优先步骤与排查，不确定时明确说“当前帮助文档暂未覆盖或系统暂不支持”。\n");
        prompt.append("7. 提到页面入口时使用 Markdown 链接 [页面名称](/path)，只能使用下面列出的入口。\n");
        prompt.append(PRIVACY_HINT).append(" 用户消息中如出现手机号、身份证号等敏感信息，不要复述。\n\n");
        prompt.append("当前页面路径：")
                .append(context.currentPath() == null ? "未知" : context.currentPath()).append('\n');
        if (context.principal() != null) {
            prompt.append("当前用户通道：").append(context.principal().audience()).append('\n');
            prompt.append("当前用户角色/权限：")
                    .append(String.join(", ", context.principal().authorities())).append('\n');
        }
        if (context.unsupportedText() != null && !context.unsupportedText().isBlank()) {
            prompt.append("识别到用户问题可能涉及系统边界：").append(context.unsupportedText()).append('\n');
        }
        if (context.guardAnswer() != null && !context.guardAnswer().isBlank()) {
            prompt.append("识别到常见拦截排查：").append(context.guardAnswer()).append('\n');
        }
        prompt.append("当前用户可点击的站内入口（仅可使用以下列表中的入口）：\n");
        if (context.permittedRoutes().isEmpty()) {
            prompt.append("- 无\n");
        } else {
            for (KnowledgeModels.Route route : context.permittedRoutes()) {
                prompt.append("- ").append(route.title()).append(" ").append(route.path()).append('\n');
            }
        }
        if (!context.references().isEmpty()) {
            prompt.append("\n检索到的帮助依据：\n");
            for (KnowledgeModels.Chunk chunk : context.references()) {
                prompt.append("【").append(chunk.docTitle()).append(" - ")
                        .append(chunk.sectionTitle()).append("】")
                        .append(chunk.content()).append("\n");
            }
        }
        return prompt.toString();
    }

    @Override
    public String privacyHint() {
        return PRIVACY_HINT;
    }

    @Override
    public String unsupportedPrefix() {
        return "该问题属于当前系统不支持的能力：";
    }

    @Override
    public String unsupportedSuffix() {
        return "\n如果你需要了解现有替代流程，可以继续按当前岗位相关的入口提问。";
    }

    @Override
    public String guardPrefix() {
        return "常见拦截排查：";
    }

    @Override
    public String handbooksPrefix() {
        return "根据帮助手册，可以按以下要点操作：\n\n";
    }

    @Override
    public String notCoveredMessage() {
        return "当前帮助文档暂未覆盖这个问题，或系统暂不支持该操作。"
                + "\n可以尝试换一种更具体的问法（例如“怎么发起移线”“清退分销商前需要满足什么条件”）。";
    }

    @Override
    public String offlineSuffix() {
        return "当前为离线检索模式，以上内容摘自内置帮助手册；若入口未显示，说明当前角色无该页面权限。";
    }

    @Override
    public String llmErrorPrefix(boolean hasStrongHit) {
        return hasStrongHit
                ? "当前外部模型暂时不可用，以下为离线检索结果：\n"
                : "当前外部模型暂时不可用，已切换为离线检索模式。";
    }

    @Override
    public String emptyReplyFallback() {
        return "当前帮助文档暂未覆盖或系统暂不支持，请补充具体业务名称或换个问法。";
    }

    @Override
    public String streamErrorMessage() {
        return "帮助助手暂时无法回答，请稍后重试。";
    }
}
