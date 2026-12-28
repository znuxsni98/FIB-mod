# FIB-mod 项目模块开发约定

> 适用于 `znuxsni98/FIB-mod`（Minecraft 1.20.1 / Forge 47.4.x / Create 6.0.8 / GeckoLib 4.8.4）。

## 1. 标准功能模块目录模板
每个新增功能模块放在 `com.fib.fib.<feature>/` 下，遵循以下子包划分：
- `data/`：`SimpleJsonResourceReloadListener`、不可变配置 Record/POJO、JSON 编解码与网络同步编解码。
- `capability/`：`I<Feature>Data`、实现类、Provider（必须绑定 `event.addListener(provider::invalidate)`）。
- `runtime/`：事件监听、核心 Manager、定时清理逻辑（全局清理统一挂 `ServerTickEvent`，禁止挂 `PlayerTickEvent`）。
- `network/`：`*C2SPacket`、`*S2CPacket`，客户端处理逻辑抽到 `Client*SyncHandler` 并通过 `DistExecutor.unsafeRunWhenOn(Dist.CLIENT, ...)` 调用。
- `client/`：所有客户端事件、渲染器、HUD、按键；类上必须标注 `@Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, bus = ..., value = Dist.CLIENT)`。
- `bridge/`：该模块访问可选第三方模组的唯一隔离层。

## 2. 命名与注册红线
- 全部类使用标准 `PascalCase`（禁止新增 `Upper_Snake_Case` 方块类或 `ALL_CAPS` 交易类）。
- 所有资源与注册名统一使用 `FIBMod.MOD_ID`（`"fib_mod"`），禁止新增 `"fib"` 命名空间引用（兼容旧存档/整合包 ID 时必须集中标注为 `LEGACY_ID` 常量）。
- 禁止在 `DeferredRegister` 之外留存未注册的物品/方块/实体孤儿类；所有 `Item.initializeClient` 引用客户端渲染器时必须包裹在 `DistExecutor.unsafeRunWhenOn(Dist.CLIENT, ...)` 中。

## 3. 第三方模组软兼容红线（参考 `SentryArmRadioCompat` 标杆）
- **硬依赖同步原则**：任何在公共类中直接 `implements` 或 `import` 外部 API（如 `ICurioItem`、`IAmmo`）的模组，必须同步在 `mods.toml` 中声明 `mandatory = true`；否则一律改走软兼容桥接。
- **零无条件事件订阅**：监听可选模组事件时，禁止使用 `@Mod.EventBusSubscriber`，必须在 `FIBMod` 中通过 `if (ModList.get().isLoaded("<modid>"))` 手动注册独立桥接类。
- **反射一次性缓存**：禁止在 `tick()` 或战斗热路径中直接调用 `Class.forName` / `getMethod`；统一使用 `volatile boolean initialized` + `synchronized` 懒加载并缓存 `Class`/`Method`/`Field`。
- **Mixin 软兼容**：针对可选模组的 Mixin 必须使用 `@Pseudo` + `remap = false` 并在 `FibMixinPlugin.shouldApplyMixin` 中用 `FMLLoader.getLoadingModList().getModFileById(...) != null` 门控；禁止使用 `@Overwrite`/`@Redirect`，优先使用 MixinExtras `@ModifyExpressionValue` / `@WrapOperation` / `@WrapMethod`（配合 `try/finally` 管理 `ThreadLocal`）。

## 4. 网络包（C2S）强制安全清单
每一个新写或修改的 C2S Packet 在 `handle()` 中必须逐条通过以下 6 项检查：
1. **发送者校验**：`ServerPlayer player = ctx.get().getSender(); if (player == null) return;`
2. **权属与权限**：炮塔/网络操作必须校验 `net.isMember(player.getUUID())` 或 `turret.canAccess(player)`；方块机器操作必须校验 `player.containerMenu` 与目标 `BlockEntity` 绑定一致。
3. **区块与距离**：访问 `BlockPos` 前必须先 `if (!level.isLoaded(pos)) return;` 并校验 `distanceToSqr`（防止跨图同步载块 DoS）。
4. **输入边界**：所有 `float`/`double` 做 `isFinite` 校验；集合/数组/字符串/NBT 强制长度与节点数上限；规则选择以服务端权威计算为准。
5. **幂等状态**：尽量传显式目标值（如 `set(index, value)`）而非纯 `toggle()`，避免丢包/连点状态反转。
6. **完结标记**：`ctx.get().setPacketHandled(true);` 不可遗漏。

## 5. 生命周期、性能与错误处理规范
- **静态缓存必配清理钩子**：凡是在静态字段声明可变 `Map`/`Set`/`List`，必须在 `ServerStoppingEvent`、`LevelEvent.Unload` 或 `PlayerLoggedOutEvent` 中显式清理，并在代码审查中检查调用点是否真实挂载。
- **HUD 渲染过滤**：优先注册 Forge `IGuiOverlay`；若使用 `RenderGuiOverlayEvent.Post`，第一行必须过滤 `event.getOverlay() == VanillaGuiOverlay.HOTBAR.type()`。
- **先校验后消耗**：机器合成、克隆、发射逻辑必须先验证目标实体/产出物创建成功，再对槽位执行 `shrink()` 或扣电。
- **禁止无日志吞异常**：非预期 `catch (Throwable/Exception)` 必须至少输出限频 `LOGGER.debug/warn`，禁止空 `catch {}` 掩盖配置或数据错误。
