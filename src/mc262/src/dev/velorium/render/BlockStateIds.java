package dev.velorium.render;

import com.google.common.collect.UnmodifiableIterator;
import dev.velorium.Velorium;
import dev.velorium.pack.id.BlockIds;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.Map.Entry;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet.Named;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.Property;

public final class BlockStateIds {
   public static final int NONE = 0;
   public static final int PACKED_MASK = 8388607;
   private static final int MAX_ID = 4194302;
   private static final int FLUID = 1;
   private static volatile Object2IntMap<BlockState> table = empty();
   private static volatile int generation;

   private BlockStateIds() {
   }

   static void install(BlockIds ids) {
      Object2IntMap<BlockState> built = empty();
      List<String> unknown = new ArrayList<>();
      Set<String> widened = new TreeSet<>();

      for (BlockIds.Entry entry : ids.entries()) {
         if (entry.id() > 4194302) {
            unknown.add("block." + entry.id() + ", too large for the mesh to carry");
         } else if (entry.tag()) {
            addTag(entry, built, unknown, widened);
         } else {
            addBlock(entry, built, unknown, widened);
         }
      }

      Object2IntMap<BlockState> previous = table;
      table = built;
      generation++;
      if (!ids.isEmpty()) {
         Velorium.logger()
            .info(
               "{} of this pack's {} block declarations reach {} block states, in block table {}",
               new Object[]{ids.entries().size() - unknown.size(), ids.entries().size(), built.size(), generation}
            );
      }

      if (!unknown.isEmpty()) {
         Velorium.logger().info("{} name nothing this game has and are dropped: {}", unknown.size(), unknown);
      }

      if (!widened.isEmpty()) {
         Velorium.logger()
            .warn(
               "{} filters name a property their block has not got, so the declarations that carry them bind more states than the pack named: {}",
               widened.size(),
               widened
            );
      }

      ids.problems().forEach(problem -> Velorium.logger().warn("{}", problem));
      rebuildIfMoved(previous, built);
   }

   private static void rebuildIfMoved(Object2IntMap<BlockState> previous, Object2IntMap<BlockState> built) {
      Minecraft minecraft = Minecraft.getInstance();
      if (minecraft != null && minecraft.level != null && !previous.equals(built)) {
         Velorium.logger()
            .info("The block ids moved, from {} states to {}. The sections carry them, so they are all built again", previous.size(), built.size());
         minecraft.levelExtractor.allChanged();
      }
   }

   public static int packed(BlockState state) {
      int id = table.getInt(state);
      return id < 0 ? 0 : packedFrom(id);
   }

   public static int packedFluid(BlockState state) {
      return (state == null ? 0 : packed(state)) | 1;
   }

   public static int id(BlockState state) {
      return table.getInt(state);
   }

   public static int generation() {
      return generation;
   }

   private static int packedFrom(int id) {
      return id + 1 << 1;
   }

   private static void addBlock(BlockIds.Entry entry, Object2IntMap<BlockState> into, List<String> unknown, Set<String> widened) {
      Identifier identifier;
      try {
         identifier = Identifier.fromNamespaceAndPath(entry.namespace(), entry.path());
      } catch (RuntimeException var6) {
         unknown.add(entry.name());
         return;
      }

      Block block = BuiltInRegistries.BLOCK.get(identifier).<Block>map(Holder::value).orElse(null);
      if (block == null) {
         unknown.add(entry.name());
      } else {
         add(block, entry, into, widened);
      }
   }

   private static void addTag(BlockIds.Entry entry, Object2IntMap<BlockState> into, List<String> unknown, Set<String> widened) {
      List<Named<Block>> found = BuiltInRegistries.BLOCK
         .getTags()
         .filter(
            tag -> tag.key().location().getNamespace().equalsIgnoreCase(entry.namespace()) && tag.key().location().getPath().equalsIgnoreCase(entry.path())
         )
         .toList();
      if (found.isEmpty()) {
         unknown.add("%" + entry.name());
      } else {
         found.forEach(tag -> tag.forEach(block -> add((Block)block.value(), entry, into, widened)));
      }
   }

   private static void add(Block block, BlockIds.Entry entry, Object2IntMap<BlockState> into, Set<String> widened) {
      StateDefinition<Block, BlockState> states = block.getStateDefinition();
      if (entry.predicates().isEmpty()) {
         states.getPossibleStates().forEach(statex -> into.putIfAbsent(statex, entry.id()));
      } else {
         Map<Property<?>, String> wanted = new LinkedHashMap<>();
         entry.predicates().forEach((key, value) -> {
            Property<?> property = states.getProperty(key);
            if (property == null) {
               widened.add("block." + entry.id() + " " + entry.name() + " on " + key);
            } else {
               wanted.put(property, value);
            }
         });
         UnmodifiableIterator var6 = states.getPossibleStates().iterator();

         while (var6.hasNext()) {
            BlockState state = (BlockState)var6.next();
            if (matches(state, wanted)) {
               into.putIfAbsent(state, entry.id());
            }
         }
      }
   }

   private static boolean matches(BlockState state, Map<Property<?>, String> wanted) {
      for (Entry<Property<?>, String> condition : wanted.entrySet()) {
         Property property = condition.getKey();
         if (!condition.getValue().equals(property.getName(state.getValue(property)))) {
            return false;
         }
      }

      return true;
   }

   private static Object2IntMap<BlockState> empty() {
      Object2IntMap<BlockState> map = new Object2IntOpenHashMap();
      map.defaultReturnValue(-1);
      return map;
   }
}
