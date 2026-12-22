package com.mohistmc.academy.architecture;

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
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

/**
 * 全项目通用、又无法靠运行一次来证明的规则。检查对象是编译后的字节码，
 * 所以改名、换行、调整写法都不会误报。
 */
final class ArchitectureRulesTest {
    private static final Path CLASSES = Path.of("build/classes/java/main");
    private static final Path ASSETS = Path.of("build/resources/main/assets/academy");
    private static final String MOD = "com/mohistmc/academy/";
    private static final String DATA = MOD + "skill/PlayerAbilityData";
    private static final Map<String, ClassNode> ALL = new HashMap<>();

    @BeforeAll
    static void readClasses() throws IOException {
        try (Stream<Path> files = Files.walk(CLASSES)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".class")).toList()) {
                ClassNode node = new ClassNode();
                new ClassReader(Files.readAllBytes(file)).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
                ALL.put(node.name, node);
            }
        }
        assertTrue(ALL.size() > 300, "expected the compiled mod in " + CLASSES);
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
        for (String payer : callers(call -> call.owner.equals(MOD + "config/DynamicSkillRules") && call.name.equals("tryPay"))) {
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
    void savedPlayerDataHoldsNoEntityOrLevel() {
        for (String owner : List.of(DATA, DATA + "Codec")) {
            assertEquals(List.of(), ALL.get(owner).fields.stream().map(field -> field.desc)
                    .filter(desc -> desc.contains("net/minecraft/world/entity/") || desc.contains("Level;")
                            || desc.contains("/ServerPlayer;")).toList(), owner);
        }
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
