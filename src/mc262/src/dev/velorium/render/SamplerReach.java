package dev.velorium.render;

import com.mojang.blaze3d.vulkan.glsl.IntermediaryShaderModule;
import com.mojang.blaze3d.vulkan.glsl.VeloriumSamplerAccess;
import dev.velorium.Velorium;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.spvc.Spvc;
import org.lwjgl.util.spvc.SpvcReflectedResource;
import org.lwjgl.util.spvc.SpvcReflectedResource.Buffer;

public final class SamplerReach {
   private static final int SAMPLED_IMAGE = 7;
   private static final boolean DECLARED = Boolean.getBoolean("velorium.declaredSamplers");
   private static final AtomicLong WALKED = new AtomicLong();
   private static final AtomicLong NARROWED = new AtomicLong();
   private static final AtomicLong DROPPED = new AtomicLong();

   private SamplerReach() {
   }

   public static String cacheWord() {
      return DECLARED ? "declared-samplers" : "reached-samplers";
   }

   // 26.2 form: the module is an immutable record here, so narrowing
   // rebuilds it with the unreached samplers left out rather than storing
   // the set on the module for a later descriptor pass.
   public static IntermediaryShaderModule narrow(String filename, IntermediaryShaderModule module) {
      if (DECLARED || module.spirv() == null || !RawLocals.ours(filename)) {
         return module;
      } else {
         WALKED.incrementAndGet();
         Set<String> unreached = unreached(module.spirv());
         if (unreached.isEmpty()) {
            return module;
         } else {
            IntermediaryShaderModule narrowed = VeloriumSamplerAccess.withoutUnreached(module, unreached);
            int gone = module.samplers().size() - narrowed.samplers().size();
            if (gone == 0) {
               return module;
            } else {
               NARROWED.incrementAndGet();
               DROPPED.addAndGet(gone);
               return narrowed;
            }
         }
      }
   }

   public static void say(long compiled) {
      long walked = WALKED.getAndSet(0L);
      long narrowed = NARROWED.getAndSet(0L);
      long dropped = DROPPED.getAndSet(0L);
      if (DECLARED) {
         Velorium.logger()
            .warn(
               "Every DECLARED sampler given a binding, asked for by -Dvelorium.declaredSamplers ({} modules built this load, none walked): a pack whose shared include declares more samplers than a stage reads is numbered past Metal's sixteen slots, which on Apple hardware takes an allocated set or is refused",
               compiled
            );
      } else {
         Velorium.logger()
            .info(
               "Samplers bound from what a module reaches: {} dropped across {} of the {} pack modules walked ({} modules built this load in all, the game's and Sodium's among them)",
               new Object[]{dropped, narrowed, walked, compiled}
            );
      }
   }

   private static Set<String> unreached(ByteBuffer spirv) {
      MemoryStack stack = MemoryStack.stackPush();

      Set var21;
      label223: {
         Set var22;
         label224: {
            Set var23;
            label225: {
               Set var24;
               label226: {
                  Set var26;
                  label227: {
                     label228: {
                        Set<String> unreached;
                        label229: {
                           Object var13;
                           try {
                              PointerBuffer pointer = stack.callocPointer(1);
                              if (Spvc.spvc_context_create(pointer) != 0) {
                                 var21 = Set.of();
                                 break label223;
                              }

                              long context = pointer.get(0);

                              try {
                                 if (Spvc.spvc_context_parse_spirv(context, spirv.asIntBuffer(), spirv.remaining() / 4, pointer) != 0) {
                                    var22 = Set.of();
                                    break label224;
                                 }

                                 long ir = pointer.get(0);
                                 if (Spvc.spvc_context_create_compiler(context, 0, ir, 1, pointer) != 0) {
                                    var23 = Set.of();
                                    break label225;
                                 }

                                 long compiler = pointer.get(0);
                                 if (Spvc.spvc_compiler_create_shader_resources(compiler, pointer) != 0) {
                                    var24 = Set.of();
                                    break label226;
                                 }

                                 List<String> declared = sampledImages(stack, pointer.get(0));
                                 if (declared.isEmpty()) {
                                    var26 = Set.of();
                                    break label227;
                                 }

                                 if (Spvc.spvc_compiler_get_active_interface_variables(compiler, pointer) != 0) {
                                    var26 = Set.of();
                                    break label228;
                                 }

                                 long active = pointer.get(0);
                                 if (Spvc.spvc_compiler_create_shader_resources_for_active_variables(compiler, pointer, active) != 0) {
                                    unreached = Set.of();
                                    break label229;
                                 }

                                 unreached = new HashSet<>(declared);
                                 unreached.removeAll(sampledImages(stack, pointer.get(0)));
                                 var13 = unreached;
                              } finally {
                                 Spvc.spvc_context_destroy(context);
                              }
                           } catch (Throwable var20) {
                              if (stack != null) {
                                 try {
                                    stack.close();
                                 } catch (Throwable var18) {
                                    var20.addSuppressed(var18);
                                 }
                              }

                              throw var20;
                           }

                           if (stack != null) {
                              stack.close();
                           }

                           return (Set<String>)var13;
                        }

                        if (stack != null) {
                           stack.close();
                        }

                        return unreached;
                     }

                     if (stack != null) {
                        stack.close();
                     }

                     return var26;
                  }

                  if (stack != null) {
                     stack.close();
                  }

                  return var26;
               }

               if (stack != null) {
                  stack.close();
               }

               return var24;
            }

            if (stack != null) {
               stack.close();
            }

            return var23;
         }

         if (stack != null) {
            stack.close();
         }

         return var22;
      }

      if (stack != null) {
         stack.close();
      }

      return var21;
   }

   private static List<String> sampledImages(MemoryStack stack, long resources) {
      PointerBuffer list = stack.callocPointer(1);
      PointerBuffer count = stack.callocPointer(1);
      if (Spvc.spvc_resources_get_resource_list_for_type(resources, 7, list, count) != 0) {
         return List.of();
      } else {
         int found = (int)count.get(0);
         if (found == 0) {
            return List.of();
         } else {
            List<String> names = new ArrayList<>(found);
            Buffer reflected = SpvcReflectedResource.create(list.get(0), found);

            for (int index = 0; index < found; index++) {
               names.add(((SpvcReflectedResource)reflected.get(index)).nameString());
            }

            return names;
         }
      }
   }

}
