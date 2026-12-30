# ld-distro-dms

多租户 B2B2C 多级分销商管理系统，负责分销商网络、正逆向分销订单、分润计算与分销商结算账务。

## 核心术语

**租户（Tenant）**：
平台上独立运营自身分销网络、分润规则、订单与账务体系的品牌方或商家组织。
_Avoid_：商户、公司、工作空间、机构

**平台超级管理员（Platform Admin）**：
负责平台级运维与治理的运营身份，拥有租户开通、启停、跨租户配置干预及平台管理员维护权限，不归属于任何单一 **租户（Tenant）**。
_Avoid_：系统用户、总管理员、超级账号

**租户运营账号（Tenant User）**：
归属于特定 **租户（Tenant）** 的后台工作人员身份（如租户管理员、运营、财务），通过角色与 **权限点（Permission）** 访问本租户后台能力，与 **分销商（Distributor）** 相互独立。
_Avoid_：用户、员工、子账号、商家账号

**权限点（Permission）**：
租户后台最小粒度的受控操作能力标识（例如分销商审核、移线、提现审批、明文隐私查看、数据导出），通过角色聚合后授予 **租户运营账号（Tenant User）**。
_Avoid_：菜单项、按钮权限、功能码

**分销商（Distributor）**：
在某个 **租户（Tenant）** 下注册、向终端消费者推广商品并基于归因订单获取 **分润（Commission）** 的个人或主体。
_Avoid_：代理、推客、合伙人、渠道商、用户

**分销商层级关系（Distributor Hierarchy）**：
同一 **租户（Tenant）** 内各 **分销商（Distributor）** 之间的多级上下级树形结构与等级体系。
_Avoid_：团队树、上下线、组织架构

**分销商等级（Distributor Tier）**：
**租户（Tenant）** 内用于衡量 **分销商（Distributor）** 成长阶段与分润权益的有序级别，由等级序号与晋升条件定义；支持在订单结算时自动晋升（一期只升不降）或由租户后台人工调级。
_Avoid_：会员等级、代理级别、头衔

**移线（Re-parenting）**：
由 **租户（Tenant）** 后台人工调整某位 **分销商（Distributor）** 上级节点的操作；移线时其下级子树跟随移动，禁止成环，且仅影响后续新订单的 **归因快照（Attribution Snapshot）**。
_Avoid_：改上级、转团队、换线

**清退（Termination）**：
由 **租户（Tenant）** 后台对 **分销商（Distributor）** 执行的终态退出操作，不可恢复；清退前须结清或人工核销其 **结算账户（Settlement Account）** 余额与 **待抵扣欠款（Arrears）**，清退后其直属下级自动上移挂靠至原有效上级或租户根节点。
_Avoid_：注销、删除分销商、拉黑

**归因快照（Attribution Snapshot）**：
在 **分销订单（Distribution Order）** 创建瞬间固化的相关 **分销商层级关系（Distributor Hierarchy）**（包含上级链条与当时等级），用于确保即使后续发生移线或调级，**分润（Commission）** 计算与冲正仍保持一致。
_Avoid_：关系缓存、订单上下文

**分销订单（Distribution Order）**：
由终端消费者（在上游商城或渠道）下单并归因到某个 **分销商（Distributor）** 的正向零售订单，由一条或多条 **订单行（Order Item）** 组成，是驱动 **分润（Commission）** 计算的源头单据。
_Avoid_：采购单、交易单、销售单

**订单行（Order Item）**：
**分销订单（Distribution Order）** 中单个 SKU 维度的商品明细，是计算 **分润基数（Commissionable Amount）** 与部分退款精准冲正的最小核算粒度。
_Avoid_：子订单、商品项、订单明细

**分润基数（Commissionable Amount）**：
某条 **订单行（Order Item）** 实际参与 **分润（Commission）** 计算的金额，默认取扣除优惠后的商品实付金额，不含运费。
_Avoid_：计佣金额、实付总额、基数

**逆向订单（Reverse Order）**：
关联到某笔 **分销订单（Distribution Order）** 及其 **订单行（Order Item）** 的售后退款或退货单据，用于触发对应 **分润（Commission）** 的 **分润冲正（Commission Reversal）**。
_Avoid_：退款、退货、取消单

**分润（Commission）**：
依据 **租户（Tenant）** 的 **分润规则（Commission Rule）** 为某笔 **分销订单（Distribution Order）** 计算出的应付 **分销商（Distributor）** 奖励金额，具备待结算、已结算、已冲正等状态。
_Avoid_：利润、返点、奖金、打款

**分润规则（Commission Rule）**：
**租户（Tenant）** 配置的佣金计算策略，按分销商等级、层级关系以及外部商品/类目覆盖条件决定各相关 **分销商（Distributor）** 的分润比例或金额。
_Avoid_：分润配置、政策、费率表

**等级极差（Tier Differential）**：
沿 **归因快照（Attribution Snapshot）** 向上遍历时，高阶 **分销商（Distributor）** 基于自身等级费率与已分配最高等级费率之差获得的额外 **分润（Commission）**；遇到平级或越级（上级等级费率不高于已分配最高费率）时不产生极差。
_Avoid_：级差奖、团队管理奖、平级奖

**自购返佣（Self-Purchase Commission）**：
当 **分销商（Distributor）** 本人作为终端消费者下单并归因到自己时，决定该分销商是否直接获得直推 **分润（Commission）** 的租户级策略；关闭时该分销商视同普通消费者，归因起点顺延至其直属上级。
_Avoid_：自买省钱、内部购佣金

**SKU/类目覆盖规则（Item Override Rule）**：
针对特定外部商品或外部类目，覆盖默认 **分润规则（Commission Rule）** 的例外配置（包括不参与分润、定制比例或按件固定金额），按 SKU 优先于类目、类目优先于默认规则生效。
_Avoid_：商品白名单、特殊佣金表

**分润冲正（Commission Reversal）**：
由 **逆向订单（Reverse Order）** 触发的反向分润调整记录，用于按比例或全额扣减对应 **分润（Commission）**；若原分润已结算提现，则记为 **结算账户（Settlement Account）** 的 **待抵扣欠款（Arrears）**。
_Avoid_：回退、退款扣佣、撤回

**结算账户（Settlement Account）**：
**分销商（Distributor）** 在所属 **租户（Tenant）** 下的资金账本，记录冻结余额、可提现余额、**待抵扣欠款（Arrears）**、记账流水与提现申请。
_Avoid_：钱包、余额、银行账户

**待抵扣欠款（Arrears）**：
因已结算或已提现的 **分润（Commission）** 发生 **分润冲正（Commission Reversal）** 而产生的负余额状态；存在欠款时禁止提现，后续新结算的分润优先自动抵扣。
_Avoid_：坏账、透支、负账单

**售后期（Settlement Window）**：
**分销订单（Distribution Order）** 确认收货后、**分润（Commission）** 从冻结状态转为可提现状态前必须等待的固定天数（`T+N`），由 **租户（Tenant）** 配置。
_Avoid_：锁定期、账期、冻结期

**结算挂起（Settlement Hold）**：
当 **分销订单（Distribution Order）** 到达 **售后期（Settlement Window）** 截止时间、但仍存在处理中的 **逆向订单（Reverse Order）** 时，暂停其 **分润（Commission）** 解冻结算的保护状态。
_Avoid_：暂停结算、延期结算

**提现申请（Withdrawal Request）**：
**分销商（Distributor）** 从自身 **结算账户（Settlement Account）** 可提现余额中发起的资金提取请求，包含申请金额、手续费、实到金额与审批/打款状态。
_Avoid_：提现单、打款单、出金申请

**打款执行单（Payout Order）**：
针对某笔已审批通过的 **提现申请（Withdrawal Request）** 向外部支付渠道发起的一次具体资金划拨尝试记录；单笔提现失败后可由租户财务发起多次原单重试，每次尝试对应独立的打款执行单。
_Avoid_：提现单、转账记录、出款流水

**账户止付（Account Freeze）**：
由 **租户（Tenant）** 财务对某位 **分销商（Distributor）** 的 **结算账户（Settlement Account）** 施加的独立提现风控冻结状态，禁止发起新提现，但不改变该分销商的推广身份与层级关系。
_Avoid_：冻结分销商、封号、禁提

**人工核销（Manual Clearance）**：
由 **租户（Tenant）** 财务在执行 **清退（Termination）** 前，对 **分销商（Distributor）** **结算账户（Settlement Account）** 中无在途打款的剩余冻结余额、可提现余额及 **待抵扣欠款（Arrears）** 执行的人工清零结账操作，须记录核销原因与资金流水。
_Avoid_：强行清零、坏账删除、抹账

**外部渠道（External Channel）**：
归属于特定 **租户（Tenant）**、与本系统进行业务数据同步或资金出金交互的外部系统接入配置（包括上游商城回调来源与三方打款通道）。
_Avoid_：第三方、平台、店铺、网关

**开放回调（Open Callback）**：
上游商城或 ERP 在发生订单支付、履约状态变更或售后逆向事件时，通过签名认证的开放接口主动推送至本系统的事件通知。
_Avoid_：钩子、通知接口、同步请求

**打款通道（Payout Channel）**：
**租户（Tenant）** 用于执行 **提现申请（Withdrawal Request）** 资金发放的外部支付渠道（如微信、支付宝或银行卡），需支持发起打款与异步查单确认终态。
_Avoid_：支付网关、转账接口、出款渠道

**业务单据（Business Document）**：
系统中记录交易、分润与资金流转事实、具备完整业务生命周期时间戳、且支持标准化查询与对账导出的核心凭证与流水集合；包括 **分销订单（Distribution Order）**、**订单行（Order Item）**、**逆向订单（Reverse Order）**、**分润（Commission）** 明细、**分润冲正（Commission Reversal）** 流水、**结算账户（Settlement Account）** 资金流水账本、**提现申请（Withdrawal Request）** 与 **打款执行单（Payout Order）**。
_Avoid_：报表、业务表、单子、台账

**受控导出（Controlled Export）**：
在严格遵循当前身份的数据隔离边界、脱敏口径、时间跨度与行数上限、频次限流及审计留痕前提下，将 **业务单据（Business Document）** 按查询条件生成可对账文件的受保护操作。
_Avoid_：全量导出、拉表、下载数据

---

# 应用内帮助助手与外部智能体（Assistant & External Agent）

本上下文统一应用内帮助能力与外部 AI 应用的业务语义，二者均保持只读边界：应用内帮助助手只回答系统使用与业务规则问题，外部智能体仅能按委托授权范围只读访问租户业务数据，均不触发任何写操作。

**应用内帮助助手（In-App Help Assistant）**：
在平台端或租户端界面内，面向当前登录的平台超级管理员或租户运营账号提供系统操作指引、业务规则解释与站内可达入口推荐的只读问答助手，按受众隔离，不读取实时业务单据或敏感个人数据。
_Avoid_：客服机器人、AI 代理、聊天插件、外部智能体

**帮助知识包（Knowledge Bundle）**：
构建期由终端用户帮助手册、产品规格、领域术语表与系统路由/权限白名单编译生成、随发布版本一同交付的确定性只读脱敏知识产物。
_Avoid_：向量库、源码库、原始帮助文档

**外部智能体（External Agent）**：
经 **租户运营账号（Tenant User）** 通过 **委托授权（Delegated Authorization）** 接入、按授权只读业务域子集访问本租户数据的外部 AI 应用，不开放写操作与明文隐私查看能力。
_Avoid_：平台超级管理员（Platform Admin）、内部助手、第三方机器人

**委托授权（Delegated Authorization）**：
**租户运营账号（Tenant User）** 将自身只读业务域权限子集授予 **外部智能体（External Agent）** 的可撤销授权关系；授权仅面向租户运营账号、仅限只读洞察，并随账号或租户状态变化、权限调整或主动撤销而立即失效。
_Avoid_：免登令牌、API Key 授权、永久授权
