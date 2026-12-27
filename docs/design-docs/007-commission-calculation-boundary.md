# 007 纯领域分润计算引擎设计方案（规则边界、领域模型与尾差守恒）

- **状态**：Accepted
- **最近更新**：2026-12-27
- **关联文档**：[GLOSSARY.md](../../GLOSSARY.md)、[core-business-flows.md](../product-specs/core-business-flows.md)、[003-order-item-commission-and-negative-balance-reversal.md](003-order-item-commission-and-negative-balance-reversal.md)、[005-database-schema-design.md](005-database-schema-design.md)

## 背景与问题

[003-order-item-commission-and-negative-balance-reversal.md](003-order-item-commission-and-negative-balance-reversal.md) 已确定订单行粒度算佣、归因快照固化与负余额抵扣三大支柱。在进入 `dms-commission` 编码前，必须将所有决定资金精确性与模块解耦的领域边界一次性锁定：
1. `HYBRID`（多级固定比例 + 等级极差）叠加语义、`TIER_DIFF` 费率索引键、平级/越级与缺失等级兜底；
2. 租户关闭自购返佣时的有效归因起点，以及 `max_commission_depth` 对多级与极差的截断范围；
3. `cms_rule_item_override`（SKU / 类目覆盖）的优先级、按件固定金额多受益人语义及超实付额封顶截断顺序；
4. 整型分与万分比的舍入方向、单订单行理论总佣金率封顶、多次部分退款及无行明细整单分摊的尾差守恒；
5. `dms-commission` 纯领域引擎的零框架边界、值对象、输入/输出契约与正逆向服务拆分。

## 约束

- **零浮点纯整数运算**：金额统一复用 `dms-common` 的 `Money`（`BIGINT` 分），比例统一使用 `RateBps`（整型万分比，`0..10000`），严禁浮点计算。
- **零框架纯领域层**：`com.ld.dms.commission.domain.*` 严禁引入 Spring、MyBatis-Plus、Jackson 或数据库 Entity 依赖；JSON 解析与持久化装配全部放在 `application` / `infrastructure` 层。
- **不跨模块耦合**：`dms-commission` 仅依赖 `dms-common`，自有领域输入/输出不可变 `record`，不直接依赖 `dms-order` 或 `dms-distributor` 内部实现。
- **幂等唯一键对齐**：与 `cms_commission_record` 唯一键 `(tenant_id, order_item_id, beneficiary_distributor_id, commission_type)` 对齐，天然支持同一受益人按 `DIRECT` / `INDIRECT` / `TIER_DIFF` 独立记账。

## 决策

### 1. 自购返佣开关与有效归因链截断（统一深度硬上限）

记下单归因分销商为 `D0`，归因快照有序上级链为 `[D0, D1, D2, ...]`，租户配置最大分润深度为 `maxCommissionDepth`（默认 `2`，须 `>= 1`）：
1. **有效归因起点**：
   - **非自购订单**：有效起点为 `D0`（索引 `0`）。
   - **自购订单且开启自购返佣（`self_purchase_commission = 1`）**：有效起点为 `D0`（`D0` 拿 `DIRECT`，`D1` 拿 `INDIRECT`，极差从 `D0` 起步）。
   - **自购订单且关闭自购返佣（`self_purchase_commission = 0`）**：`D0` 视同普通消费者不拿任何分润，**有效起点顺延至 `D0` 的直属上级 `D1`**（索引 `1`；若 `D0` 无上级则有效链为空，订单不产生分润）。
2. **统一深度硬上限**：
   - 从有效归因起点起算，**最多截取前 `maxCommissionDepth` 个节点**形成「有效归因链（`effectiveChain`）」；
   - `maxCommissionDepth` 对**多级分润（`DIRECT`/`INDIRECT`）与等级极差（`TIER_DIFF`）同时生效**，严禁任何策略突破租户合规深度上限向上继续爬树。
   - 有效归因链内节点的相对深度记为 `depth = 1..effectiveChain.size()`：`depth == 1` 对应 `DIRECT`，`depth >= 2` 对应 `INDIRECT`。

### 2. SKU / 类目覆盖规则（`cms_rule_item_override`）优先级与计算模式

对每条订单行，按以下优先级命中唯一生效配置：
1. **命中顺序**：`SKU 覆盖（scope_type = SKU）` > `类目覆盖（scope_type = CATEGORY）` > `租户默认生效规则（cms_rule）`。
2. **不参与分润**：若命中的最高优先级覆盖规则 `participate = 0`，该订单行直接返回空分润列表，不产生任何多级分润或等级极差。
3. **覆盖计算模式**：
   - **`RATE_BPS`（万分比费率覆盖）**：替换对应策略的费率配置，按正常比例公式算佣；
   - **`FIXED_AMOUNT`（按件固定金额覆盖，单位：分）**：
     - 在覆盖规则中**按层级/等级直接显式配置单件固定金额（分）**（例如深度 1 每件 `500` 分、深度 2 每件 `200` 分；极差同理按 `tierLevel` 配置单件固定金额做差）；
     - 单个受益人的原始金额为 `unitFixedAmountCents * quantity`；生成的 `cms_commission_record.rate_bps` 固定记 `0`（由领域输出标记计算模式为 `FIXED_AMOUNT`）；
     - **超实付额封顶截断顺序**：同一订单行所有受益人合计分润不得超过该订单行 `commissionable_amount`。当固定金额总和超出 `commissionable_amount` 时，按确定优先级顺序逐条消耗剩余可分额度 `remainingCap`（初始值 = `commissionable_amount`）：
       ```text
       优先级顺序：DIRECT (depth=1) -> INDIRECT (depth=2..N 依次递增) -> TIER_DIFF (沿有效归因链从近到远)
       每条实得：actual = min(rawAmount, remainingCap); remainingCap -= actual
       ```
       `remainingCap` 归零后立即停止发放；不采用按比例二次缩水，避免引入二次舍入尾差。

### 3. 多级分润、等级极差（`TIER_DIFF`）与 `HYBRID` 叠加规则

1. **多级分润（`MULTI_LEVEL_RATE`）**：
   - 遍历 `effectiveChain`（`depth = 1..N`），按深度查规则配置（费率 `RateBps` 或单件固定金额），`depth == 1` 记 `DIRECT`，`depth >= 2` 记 `INDIRECT`。
2. **等级极差（`TIER_DIFF`）**：
   - 极差配置表统一按快照节点的 **`tierLevel`（等级序号，如 1/2/3）** 索引，不耦合数据库雪花 `tierId`；
   - 当某节点的 `tierLevel` 未出现在规则配置表中时，**安全视为 `0`**（跳过，不抛异常阻断算佣）；
   - 沿 `effectiveChain` 从近到远遍历，维护已分配最高值 `maxAllocated`（费率模式为 `maxRateBps`，固定金额模式为 `maxUnitFixedCents`，初始均 `0`）：
     - 若 `nodeValue > maxAllocated`，该节点获得极差 `diff = nodeValue - maxAllocated`，记为 `TIER_DIFF`，并更新 `maxAllocated = nodeValue`；
     - **平级与越级**：若 `nodeValue <= maxAllocated`，本期极差为 `0`（不落 0 分明细），**一期不做平级奖或越级奖**。
3. **混合策略（`HYBRID`）**：
   - 多级分润与等级极差**独立并行计算**，各自按 `commission_type` 输出独立分润明细行（同一受益人可同时拥有一条多级分润和一条极差明细）。
4. **规则保存前静态封顶校验（`CommissionRuleValidator`）**：
   - 费率模式下，保存/启用规则时强校验：单订单行理论最大总佣金率（多级各有效深度费率之和 + 极差表最大等级费率）**≤ 租户配置封顶比例（默认 `5000` bps 即 50%，平台硬上限 `< 10000` bps）**；
   - 固定金额模式下，强校验所有配置项非负且至少存在有效配置（单件总额合理性由运营配置校验 + 算佣期 `commissionable_amount` 实时封顶兜底）；
   - 校验失败明确拒绝（对应 API 层 `422 Unprocessable Entity`）。

### 4. 舍入规则与多次部分退款尾差守恒

1. **正向算佣舍入（`FLOOR`）**：
   ```text
   commission_amount = (commissionable_amount * rate_bps) / 10000   // 整数除法，向下取整
   ```
   结果为 `0` 分时不生成分润明细。
2. **逆向冲正不回读新规则**：
   - 逆向冲正器**严禁读取当前最新 `cms_rule`**，仅以「原订单行已固化的正向分润明细列表 + 本次退款输入」为权威输入，确保规则后续修改/停用不影响历史订单冲正守恒。
3. **订单行部分退款冲正（含全退归零兜底）**：
   - 记原分润金额 `C = commission_amount`，累计已冲正 `R = reversed_amount`，原订单行分润基数 `B = commissionable_amount`，本次该行退款额 `refund`，本次后该行累计退款额 `cum_refund`（须满足 `0 < refund <= B - prev_cum_refund`）：
     - 若 `cum_refund == B`（全额退完）：
       ```text
       reversal_amount = C - R   // 强制剩余全额冲正归零
       ```
     - 若 `cum_refund < B`（部分退款）：
       ```text
       raw_reversal    = (C * refund) / B          // 整数除法，向下取整
       reversal_amount = min(raw_reversal, C - R)  // 防累计超扣
       ```
   - 固定金额覆盖产生的分润明细，同样适用上述按 `refund / B` 比例冲正与全退归零兜底公式。
4. **无行明细整单退款分摊（尾差归属）**：
   - 当上游逆向回调仅传整单退款总额 `T`、无订单行明细时，在仍有剩余可退金额（`rem_i > 0`）的订单行间分摊：
     - 先校验 `0 < T <= sum(rem_i)`（记 `S = sum(rem_i)`）；
     - 各行先按 `alloc_i = (T * rem_i) / S` 向下取整；
     - 尾差 `delta = T - sum(alloc_i)`（`0 <= delta < 行数`）按 **剩余可退金额 `rem_i` 降序、相等时 `order_item_id` 升序** 依次补入各行（受单行 `rem_i - alloc_i` 上限约束），确保 `sum(alloc_i) == T` 严格守恒。

---

### 5. 纯领域引擎对象模型与结构设计（`com.ld.dms.commission.domain`）

#### 5.1 领域协作全景

```mermaid
flowchart LR
    subgraph Input["领域不可变输入 (record)"]
        I1["OrderItemCommissionInput<br/>订单行基数/数量/SKU/类目 + 归因快照 + 租户配置"]
        I2["CommissionRuleSpec / ItemOverrideSpec<br/>生效规则与覆盖规格"]
        I3["OrderRefundInput + ExistingCommissionRecord<br/>行级/整单退款输入 + 历史已固化分润明细"]
    end

    subgraph Services["无状态纯领域服务 (Zero Framework)"]
        V["CommissionRuleValidator<br/>规则合法性与总佣金率封顶校验"]
        C["CommissionCalculator<br/>自购起点 → 深度截断 → 覆盖匹配 → 多级/极差算佣 → 封顶截断"]
        R["CommissionReversalCalculator<br/>整单分摊尾差 → 行级比例冲正 → 全退归零兜底"]
    end

    subgraph Output["领域不可变输出 (record)"]
        O1["CommissionCalculationResult<br/>List&lt;CommissionLine&gt; (仅 > 0 分)"]
        O2["CommissionReversalResult<br/>List&lt;ItemRefundAllocation&gt; + List&lt;ReversalLine&gt;"]
    end

    I2 --> V
    I1 --> C
    I2 --> C
    C --> O1
    I3 --> R
    R --> O2
```

#### 5.2 核心值对象与枚举

| 类型 | 职责与不变式 |
| --- | --- |
| `Money`（复用 `dms-common`） | 金额值对象（`long cents`），禁止浮点 |
| `RateBps`（新增值对象） | 万分比 `int value`，构造强制校验 `0 <= value <= 10000`；提供 `applyFloor(Money base)`（使用 `Math.multiplyExact` 或 `BigInteger` 防 `long` 溢出后整除 `10000`） |
| `CommissionStrategyType` | `MULTI_LEVEL_RATE`、`TIER_DIFF`、`HYBRID` |
| `CommissionType` | `DIRECT`、`INDIRECT`、`TIER_DIFF` |
| `CalculationMode` | `RATE_BPS`、`FIXED_AMOUNT` |
| `CommissionStatus`（已有） | `PENDING`、`SETTLED`、`FULLY_REVERSED` |

> **防溢出注意**：`RateBps.applyFloor(Money)` 与 `CommissionReversalCalculator` 的 `(C * refund) / B` 乘积可能超过 `Long.MAX_VALUE`（尽管分维度极大订单才出现），领域实现应使用 `BigInteger` 做中间乘法与整除后再转 `long`，彻底杜绝溢出隐患。

#### 5.3 关键输入 / 输出 `record` 契约

- **归因与规则输入**：
  - `AttributionChainNode(long distributorId, int tierLevel)`
  - `TenantCommissionPolicy(boolean selfPurchaseEnabled, int maxCommissionDepth, RateBps maxTotalRateBps)`
  - `CommissionRuleSpec(long ruleId, CommissionStrategyType strategyType, CalculationMode mode, Map<Integer, RateBps> levelRates, Map<Integer, RateBps> tierDiffRates, Map<Integer, Money> levelFixedPerUnit, Map<Integer, Money> tierDiffFixedPerUnit)`
  - `ItemOverrideSpec(OverrideScopeType scopeType, String externalTargetId, boolean participate, CommissionRuleSpec overrideRule)`（`participate == false` 时 `overrideRule` 可为 `null`）
  - `OrderItemCommissionInput(long orderId, long orderItemId, String externalSkuId, String externalCategoryId, int quantity, Money commissionableAmount, boolean selfPurchase, List<AttributionChainNode> attributionChain, TenantCommissionPolicy policy)`
- **正向输出**：
  - `CommissionLine(long orderId, long orderItemId, long beneficiaryDistributorId, CommissionType commissionType, int depthLevel, CalculationMode calculationMode, Money commissionableAmount, RateBps rateBps, Money commissionAmount)`
- **逆向输入 / 输出**：
  - `OrderItemRefundableState(long orderItemId, Money commissionableAmount, Money alreadyRefundedAmount)`
  - `ExistingCommissionRecord(long commissionRecordId, long orderId, long orderItemId, long beneficiaryDistributorId, CommissionType commissionType, Money commissionAmount, Money alreadyReversedAmount, CommissionStatus status)`
  - `ReversalLine(long reverseOrderId, long orderId, long orderItemId, long commissionRecordId, long beneficiaryDistributorId, Money reversalAmount, CommissionStatus targetStatus)`（当 `alreadyReversed + reversal == commissionAmount` 时 `targetStatus = FULLY_REVERSED`，否则保持原状态）

---

### 6. 确定性数值演算样例

- **样例 A（`HYBRID` + 平级/越级 + 深度上限）**：
  - 订单行分润基数 `B = 10000` 分（100.00 元），非自购，`maxCommissionDepth = 3`；快照链 `D0(L1, 300bps) -> D1(L1, 300bps) -> D2(L3, 800bps) -> D3(L4, 1000bps)`；多级规则：深度 1 = `500bps`，深度 2 = `200bps`。
  - 深度截断：有效链仅取前 3 节点 `[D0, D1, D2]`，`D3` 超出深度上限不参与任何分润。
  - 多级分润：`D0` 得 `DIRECT = 500` 分；`D1` 得 `INDIRECT = 200` 分。
  - 等级极差：`D0` 得 `TIER_DIFF = 300` 分（`max=300`）；`D1` 与 `D0` 平级得 `0` 分；`D2` 得 `TIER_DIFF = floor(10000*(800-300)/10000) = 500` 分（`max=800`）。
  - 合计总分润：`500 + 200 + 300 + 500 = 1500` 分（15%）。
- **样例 B（三次部分退款全额退完的尾差归零）**：
  - 订单行 `B = 100` 分，某分润明细 `C = 10` 分，分三次退 `33` 分、`33` 分、`34` 分：
    - 第 1 次（累计退 33 < 100）：`floor(10 * 33 / 100) = 3` 分（`R = 3`）；
    - 第 2 次（累计退 66 < 100）：`floor(10 * 33 / 100) = 3` 分（`R = 6`）；
    - 第 3 次（累计退 100 == 100）：触发全退兜底，`10 - 6 = 4` 分（`R = 10`，净分润严格为 `0`）。
- **样例 C（`FIXED_AMOUNT` 超订单行实付封顶截断）**：
  - 订单行 `quantity = 1`，满减后实付 `commissionable_amount = 700` 分；SKU 固定金额覆盖配置为 `DIRECT = 600` 分/件、`INDIRECT = 300` 分/件、`TIER_DIFF(L2) = 100` 分/件（合计 1000 分 > 700 分）。
  - 按优先级顺序 `DIRECT -> INDIRECT -> TIER_DIFF` 消耗 `remainingCap = 700`：
    - `DIRECT` 得 `min(600, 700) = 600` 分（`remainingCap = 100`）；
    - `INDIRECT` 得 `min(300, 100) = 100` 分（`remainingCap = 0`）；
    - `TIER_DIFF` 额度已归零，得 `0` 分（不落明细）。
  - 合计总分润严格等于 `700` 分，不超实付额。

## 备选方案

- **四舍五入（`HALF_UP`）**：多条分润行向上入位时，总发放金额可能高于规则理论上限，不利于风控审计，故放弃。
- **关闭自购时 `D0` 不拿且 `D1` 也不顺延**：会导致分销商自购时其上级丢失原本消费者直推佣金，违背主流推客激励逻辑，故放弃。
- **`TIER_DIFF` 突破 `max_commission_depth` 无限向上爬树**：存在超层级分佣合规风险，故放弃。
- **固定金额覆盖只配整行总池再按比例二次拆分**：增加运营理解成本并引入二次舍入尾差，故放弃。

## 影响

- **正向影响**：`dms-commission` 核心资金计算逻辑 100% 确定、零框架依赖，可直接按本方案编写纯 Java 21 领域代码与参数化单测。
- **代价**：`application` 层负责把数据库 `cms_rule` / `cms_rule_item_override` 的 JSON 配置反序列化为 `CommissionRuleSpec` / `ItemOverrideSpec`；`ord_attribution_snapshot` 需记录 `isSelfPurchase` 与各节点 `tierLevel`。

## 验证方式

进入编码阶段时，在 `dms-commission` 中编写纯领域 JUnit 5 参数化单元测试，逐项验证：
1. **自购与深度上限**：非自购、自购开启、自购关闭（含无上级根节点）、快照长度 > `maxCommissionDepth` 截断多级与极差；
2. **策略与极差边界**：`MULTI_LEVEL_RATE`、`TIER_DIFF`（升序、平级、越级、未配置 `tierLevel` 跳过）、`HYBRID` 并行叠加；
3. **规则封顶校验**：单行理论总费率 ≤ 上限通过、超租户上限或 ≥ 10000 bps 拒绝；
4. **SKU/类目覆盖与固定金额截断**：`SKU > 类目 > 默认`、`participate = 0` 跳过、`FIXED_AMOUNT` 正常计算与超实付额按 `DIRECT -> INDIRECT -> TIER_DIFF` 截断；
5. **逆向冲正与尾差守恒**：行级单次/多次部分退、全退归零兜底、无行明细整单分摊尾差归属（`rem_i` 降序 + `order_item_id` 升序）、超可退金额拒绝。
