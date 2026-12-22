package com.mohistmc.academy.architecture;

import com.mohistmc.academy.skill.DynamicSkillRules;
import com.mohistmc.academy.world.entity.PlasmaOrbEntity;
import com.mohistmc.academy.skill.LegacyAdvancementBridge;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.Remapper;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;

/**
 * 全项目通用、又无法靠运行一次来证明的规则。检查对象是编译后的字节码，
 * 所以改名、换行、调整写法都不会误报。
 */
final class ArchitectureRulesTest {
    private static final Path COMMON = Path.of("build/classes/java/main"), CLIENT = Path.of("build/classes/java/client");
    private static final Path ASSETS = Path.of("build/resources/main/assets/academy");
    private static final String MOD = "com/mohistmc/academy/";
    private static final String DATA = MOD + "skill/PlayerAbilityData";
    /** 发布包里的全部类，和其中两端共用的那部分。 */
    private static final Map<String, ClassNode> ALL = new HashMap<>(), SHARED = new HashMap<>();

    @BeforeAll
    static void readClasses() throws IOException {
        readInto(SHARED, COMMON);
        ALL.putAll(SHARED);
        readInto(ALL, CLIENT);
        assertTrue(SHARED.size() > 300, "expected the compiled mod in " + COMMON);
        assertTrue(ALL.size() > SHARED.size() + 100, "expected the client classes in " + CLIENT);
    }

    private static void readInto(Map<String, ClassNode> classes, Path root) throws IOException {
        try (Stream<Path> files = Files.walk(root)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".class")).toList()) {
                ClassNode node = new ClassNode();
                new ClassReader(Files.readAllBytes(file)).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
                classes.put(node.name, node);
            }
        }
    }

    @Test
    void sharedCodeNeverTouchesClientClasses() {
        // 主代码编译时看不到模组自己的客户端类，但能看到 Minecraft 的；专用服务端上没有它们，一加载就崩。
        Set<String> leaks = new TreeSet<>();
        for (ClassNode owner : SHARED.values()) {
            owner.accept(new ClassRemapper(new ClassNode(), new Remapper() {
                @Override public String map(String type) {
                    if (Stream.of("net/minecraft/client/", "com/mojang/blaze3d/", "net/neoforged/neoforge/client/",
                            "net/neoforged/api/distmarker/OnlyIn", MOD + "client/").anyMatch(type::startsWith))
                        leaks.add(owner.name + " -> " + type);
                    return type;
                }
            }));
        }
        assertEquals(Set.of(), leaks);
        assertEquals(List.of(), ALL.keySet().stream().filter(name -> !SHARED.containsKey(name)
                && !name.startsWith(MOD + "client/")).toList(), "client classes live in the client package");
    }

    /** 从下到上；每个包只能用排在它前面的包。空字符串是入口类 AcademyCraft，由它把各部分接起来。 */
    private static final List<String> LAYERS = List.of("utils", "config", "data", "energy", "crafting", "capability", "terminal",
            "api", "world", "skill", "tutorial", "network", "worldgen", "command", "compat", "mixin", "listener", "");

    /** 还没拆开的反向依赖，数字是有几对类。只许变小：拆掉一些后把数字改小，新代码不要往上加。 */
    private static final Map<String, Integer> UPWARD = Map.of(
            "config -> data", 3, "data -> skill", 5, "energy -> api", 1, "api -> skill", 14,
            "world -> skill", 55, "world -> network", 23, "skill -> tutorial", 3, "skill -> network", 17);

    @Test
    void packagesOnlyDependOnTheLayersBelowThem() {
        Map<String, Set<String>> upward = new TreeMap<>();
        for (ClassNode owner : SHARED.values()) {
            int from = layer(owner.name);
            owner.accept(new ClassRemapper(new ClassNode(), new Remapper() {
                @Override public String map(String type) {
                    if (type.startsWith(MOD) && layer(type) > from)
                        upward.computeIfAbsent(LAYERS.get(from) + " -> " + LAYERS.get(layer(type)), key -> new TreeSet<>())
                                .add((owner.name + " -> " + type).replace(MOD, "").replaceAll("\\$\\w+", ""));
                    return type;
                }
            }));
        }
        Map<String, Integer> counts = new TreeMap<>();
        upward.forEach((layers, classes) -> counts.put(layers, classes.size()));
        assertEquals(new TreeMap<>(UPWARD), counts, () -> "dependencies on a higher layer: " + upward);
    }

    private static int layer(String type) {
        String path = type.substring(MOD.length());
        int layer = LAYERS.indexOf(path.substring(0, Math.max(0, path.indexOf('/'))));
        assertTrue(layer >= 0, () -> "add the package of " + type + " to LAYERS");
        return layer;
    }

    @Test
    void damageAlwaysGoesThroughAcademyDamageHelper() {
        // 只有它检查 PvP 开关、领地保护和伤害事件。super.hurt 是实体自己的受伤处理，不算。
        assertEquals(Set.of(MOD + "skill/AcademyDamageHelper"), callers(call -> call.getOpcode() != Opcodes.INVOKESPECIAL
                && call.name.equals("hurt") && call.desc.equals("(Lnet/minecraft/world/damagesource/DamageSource;F)Z")));
    }

    @Test
    void proficiencyOnlyGrowsThroughTheMutationService() {
        // 它负责发出熟练度事件并核对数据属于哪个玩家。
        assertEquals(Set.of(MOD + "skill/AbilityMutationService"),
                callers(call -> call.owner.equals(DATA) && call.name.equals("addProficiency")));
    }

    @Test
    void skillsSettleResourcesThroughDynamicSkillRules() {
        Set<String> direct = callers(call -> call.owner.equals(DATA)
                && Set.of("setCurrentCp", "addOverload").contains(call.name));
        direct.removeIf(name -> !name.startsWith(MOD + "skill/ability/"));
        assertEquals(Set.of(), direct);
    }

    @Test
    void skillsThatPayThemselvesDoNotAlsoPayTheBaseCost() {
        Set<String> paidTwice = new HashSet<>();
        for (String payer : callers(call -> call.owner.equals(MOD + "skill/DynamicSkillRules") && call.name.equals("tryPay"))) {
            Set<String> types = supertypes(payer);
            if (types.contains(MOD + "skill/SkillEffect") && types.stream().noneMatch(type ->
                    !type.equals(MOD + "skill/SkillEffect") && ALL.containsKey(type)
                            && ALL.get(type).methods.stream().anyMatch(m -> m.name.equals("appliesBaseResourceCost"))))
                paidTwice.add(payer);
        }
        assertEquals(Set.of(), paidTwice);
    }

    @Test
    void teleportsNeverBlockTheServerThreadOnChunkLoading() {
        Set<String> entryPoints = Set.of(MOD + "network/LocationTeleportActionPacket",
                MOD + "world/item/HandheldTeleporterItem", MOD + "network/TeleportChunkRequests");
        Set<String> blocking = callers(call -> Set.of("getChunk", "getChunkFuture", "join", "managedBlock").contains(call.name));
        blocking.retainAll(entryPoints);
        assertEquals(Set.of(), blocking);
        assertTrue(ALL.keySet().containsAll(entryPoints));
    }

    @Test
    void skillStateLivesInLiveSkillsOnly() {
        // 正在用的技能放在 LiveSkills 里，掉线、死亡、换维度、停服时由它统一收尾。世界里的效果列表用
        // ServerScoped.track 登记。除此之外按玩家或实体存的静态集合，都会漏掉某一种收尾。
        Set<String> tracked = new HashSet<>();
        eachInstruction((method, insn) -> {
            if (insn instanceof FieldInsnNode field && field.getOpcode() == Opcodes.PUTSTATIC
                    && previous(field, Opcodes.CHECKCAST) instanceof MethodInsnNode call
                    && call.owner.equals(MOD + "skill/cast/ServerScoped") && call.name.equals("track"))
                tracked.add(field.owner + "." + field.name);
        });
        assertTrue(tracked.contains(MOD + "skill/ability/aerohand/AirWallEffect.RINGS"), "ServerScoped fields were not found");
        Set<String> loose = new HashSet<>();
        for (ClassNode owner : ALL.values()) {
            if (!owner.name.startsWith(MOD + "skill/") || owner.name.startsWith(MOD + "skill/cast/")) continue;
            for (FieldNode field : owner.fields)
                if ((field.access & Opcodes.ACC_STATIC) != 0 && field.signature != null
                        && field.signature.matches("Ljava/util/.*(UUID|Player|Entity|\\$\\w+);.*")
                        && !field.signature.contains("ResourceKey<")) loose.add(owner.name + "." + field.name);
        }
        loose.removeAll(tracked);
        assertEquals(Set.of(), loose);
    }

    @Test
    void onlyTheSkillItselfKnowsItsName() {
        Set<String> ids = new HashSet<>();
        eachInstruction((method, insn) -> {
            if (insn instanceof LdcInsnNode ldc && ldc.cst instanceof String id && method.startsWith(MOD + "skill/AcademySkills#")
                    && previous(ldc, Opcodes.DUP) instanceof TypeInsnNode type && type.desc.equals(MOD + "skill/Skill$Builder"))
                ids.add(id);
        });
        assertEquals(64, ids.size(), "skills declared in AcademySkills");

        Map<String, Set<String>> known = new TreeMap<>();
        eachInstruction((method, insn) -> {
            String owner = method.substring(MOD.length()).replaceAll("[$#].*", "");
            if (insn instanceof LdcInsnNode ldc && ldc.cst instanceof String text && ids.contains(text)
                    && Stream.of("skill/ability/", "skill/passive/", "client/skill/").noneMatch(owner::startsWith)
                    && !NAME_TABLES.contains(owner)) known.computeIfAbsent(owner, key -> new TreeSet<>()).add(text);
        });
        assertEquals(new TreeMap<>(SKILL_PARTS), known);
    }

    /** 整张表就是名字：技能定义、旧存档和旧成就的改名表，还有别的注册表里碰巧同名的东西。 */
    private static final Set<String> NAME_TABLES = Set.of("skill/AcademySkills", "skill/PlayerAbilityDataMigration",
            "skill/LegacyAdvancementBridge", "command/LegacyAchievementIds", "skill/AbilityCategory",
            "world/AcademyEntities", "world/AcademyItems", "client/ClientModListener");

    /** 某个技能自己的弹射物、界面、网络包和材料，放在技能目录外，但只为它服务。 */
    private static final Map<String, Set<String>> SKILL_PARTS = Map.ofEntries(
            Map.entry("skill/AbilityResources", Set.of("brain_course", "brain_course_advanced", "mind_course")),
            Map.entry("world/entity/PlasmaOrbEntity", Set.of("plasma_cannon")),
            Map.entry("world/entity/CruiseBombEntity", Set.of("cruise_bomb")),
            Map.entry("world/entity/AeroProjectileEntity", Set.of("volcanic_ball", "air_blade", "bomber_lance")),
            Map.entry("world/entity/PsychoProjectileEntity", Set.of("psycho_needling", "psycho_throwing")),
            Map.entry("world/item/ExtraEquipmentHandler", Set.of("perfect_paper")),
            Map.entry("world/item/PaperPlaneItem", Set.of("perfect_paper")),
            Map.entry("network/FlashingActionPacket", Set.of("flashing")),
            Map.entry("network/LocationTeleportActionPacket", Set.of("location_teleport")),
            Map.entry("client/gui/LocationTeleportGui", Set.of("location_teleport")));

    /** 包括它拆出来的各部分；存了实体或世界，换维度后就会一直占着内存。 */
    @Test
    void savedPlayerDataHoldsNoEntityOrLevel() {
        Set<String> seen = new TreeSet<>();
        Deque<String> open = new ArrayDeque<>(List.of(DATA, DATA + "Codec"));
        while (!open.isEmpty()) {
            String owner = open.pop();
            if (!seen.add(owner) || !ALL.containsKey(owner)) continue;
            List<String> fields = ALL.get(owner).fields.stream().map(field -> field.desc).toList();
            assertEquals(List.of(), fields.stream().filter(desc -> desc.contains("net/minecraft/world/entity/")
                    || desc.contains("Level;") || desc.contains("/ServerPlayer;")).toList(), owner);
            for (String desc : fields) if (desc.startsWith("L" + MOD)) open.add(desc.substring(1, desc.length() - 1));
        }
        assertTrue(seen.contains(MOD + "skill/AbilityResources"), "expected the parts of the player data: " + seen);
    }

    @Test
    void everyConfigOptionIsUsed() {
        Set<String> config = new HashSet<>();
        ALL.keySet().stream().filter(name -> name.startsWith(MOD + "config/")).forEach(config::add);
        Set<String> options = new HashSet<>();
        for (String owner : config)
            ALL.get(owner).fields.stream().filter(field -> field.desc.startsWith("Lnet/neoforged/neoforge/common/ModConfigSpec$")
                    && field.desc.endsWith("Value;")).forEach(field -> options.add(owner + "." + field.name));
        assertTrue(options.size() > 40, "config options were not found");

        // 从配置类以外的代码出发，沿配置类自己的方法一路找到真正被读取的选项。
        Map<String, List<AbstractInsnNode>> bodies = new HashMap<>();
        Deque<String> open = new ArrayDeque<>();
        Set<String> seen = new HashSet<>(), used = new HashSet<>();
        eachInstruction((method, insn) -> {
            String owner = method.substring(0, method.indexOf('#'));
            if (config.contains(owner) && !method.endsWith("#<clinit>"))
                bodies.computeIfAbsent(method, key -> new ArrayList<>()).add(insn);
            else if (!config.contains(owner)) follow(insn, options, seen, open, used);
        });
        while (!open.isEmpty())
            for (AbstractInsnNode insn : bodies.getOrDefault(open.pop(), List.of())) follow(insn, options, seen, open, used);
        options.removeAll(used);
        assertEquals(Set.of(), options, "options that no code reads");
    }

    @Test
    void everyReferencedTextureAndSoundFileExists() {
        Set<String> missing = new HashSet<>();
        eachInstruction((method, insn) -> {
            if (insn instanceof LdcInsnNode ldc && ldc.cst instanceof String text
                    && text.matches("(textures|sounds|models)/[a-z0-9_/.-]+\\.(png|ogg|obj)")
                    && !(insn.getNext() instanceof MethodInsnNode call && call.name.equals("withDefaultNamespace"))
                    && !Files.isRegularFile(ASSETS.resolve(text))) missing.add(text + " in " + method);
        });
        assertEquals(Set.of(), missing);
    }

    /** 前一条指令，跳过指定的那种。 */
    private static AbstractInsnNode previous(AbstractInsnNode insn, int skipped) {
        AbstractInsnNode before = insn.getPrevious();
        while (before != null && (before.getOpcode() < 0 || before.getOpcode() == skipped)) before = before.getPrevious();
        return before;
    }

    private static void follow(AbstractInsnNode insn, Set<String> options, Set<String> seen, Deque<String> open, Set<String> used) {
        if (insn instanceof FieldInsnNode field && options.contains(field.owner + "." + field.name))
            used.add(field.owner + "." + field.name);
        if (insn instanceof MethodInsnNode call && seen.add(call.owner + "#" + call.name)) open.add(call.owner + "#" + call.name);
        if (insn instanceof InvokeDynamicInsnNode dynamic)
            for (Object argument : dynamic.bsmArgs)
                if (argument instanceof org.objectweb.asm.Handle handle && seen.add(handle.getOwner() + "#" + handle.getName()))
                    open.add(handle.getOwner() + "#" + handle.getName());
    }

    /** 调用了匹配方法的顶层类。 */
    private static Set<String> callers(Predicate<MethodInsnNode> matches) {
        Set<String> found = new HashSet<>();
        eachInstruction((method, insn) -> {
            if (insn instanceof MethodInsnNode call && matches.test(call)) found.add(method.replaceAll("[$#].*", ""));
        });
        return found;
    }

    private static void eachInstruction(BiConsumer<String, AbstractInsnNode> visitor) {
        for (ClassNode owner : ALL.values())
            for (MethodNode method : owner.methods)
                for (AbstractInsnNode insn : method.instructions) visitor.accept(owner.name + "#" + method.name, insn);
    }

    private static Set<String> supertypes(String name) {
        Set<String> found = new HashSet<>();
        Deque<String> open = new ArrayDeque<>(List.of(name));
        while (!open.isEmpty()) {
            String type = open.pop();
            if (!found.add(type) || !ALL.containsKey(type)) continue;
            open.addAll(ALL.get(type).interfaces);
            if (ALL.get(type).superName != null) open.add(ALL.get(type).superName);
        }
        return found;
    }
}
