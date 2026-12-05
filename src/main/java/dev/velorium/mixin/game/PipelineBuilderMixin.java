package dev.velorium.mixin.game;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.ShaderSource;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout.UniformDescription;
import com.mojang.renderpearl.backend.api.SpvModule;
import com.mojang.renderpearl.backend.api.BackendRenderPipeline.CreateInfo;
import com.mojang.renderpearl.backend.api.BackendRenderPipeline.CreateInfo.Shader;
import com.mojang.renderpearl.backend.api.SpvModule.Reflection.Descriptor;
import com.mojang.renderpearl.backend.api.SpvModule.Reflection.InterfaceVariable;
import com.mojang.renderpearl.backend.api.SpvModule.Reflection.Type;
import com.mojang.renderpearl.frontend.shaders.PipelineBuilder;
import dev.velorium.Velorium;
import dev.velorium.render.GeometryStage;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMaps;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import it.unimi.dsi.fastutil.objects.ReferenceArrayList;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({PipelineBuilder.class})
public abstract class PipelineBuilderMixin {
   @Unique
   private static final ThreadLocal<Map<String, Integer>> VELORIUM$WRITTEN = new ThreadLocal<>();
   @Unique
   private static final ThreadLocal<Map<String, Integer>> VELORIUM$GEOMETRY_WRITTEN = new ThreadLocal<>();

   @WrapOperation(
      method = {"generateBackendCreateInfo"},
      require = 2,
      at = {@At(
         value = "INVOKE",
         target = "Lcom/mojang/renderpearl/backend/api/SpvModule$Reflection$Descriptor;resourceType()I"
      )}
   )
   private int velorium$declaredKind(Descriptor descriptor, Operation<Integer> original) {
      int kind = (Integer)original.call(new Object[]{descriptor});
      if (kind == 2) {
         return 1;
      } else {
         return kind == 6 ? 7 : kind;
      }
   }

   @WrapOperation(
      method = {"generateBackendCreateInfo"},
      require = 2,
      at = {@At(
         value = "INVOKE",
         target = "Lcom/mojang/renderpearl/backend/api/SpvModule$Reflection$Type;dimensions()I"
      )}
   )
   private int velorium$allowLineAndVolume(Type type, Operation<Integer> original) {
      int dimensions = (Integer)original.call(new Object[]{type});
      return dimensions != 0 && dimensions != 2 ? dimensions : 1;
   }

   @WrapOperation(
      method = {"generateBackendCreateInfo"},
      require = 2,
      at = {@At(
         value = "INVOKE",
         target = "Lcom/mojang/renderpearl/frontend/shaders/PipelineBuilder;generateSlotMap(Ljava/util/List;Ljava/lang/String;Lcom/mojang/renderpearl/api/pipeline/ShaderType;)Lit/unimi/dsi/fastutil/ints/Int2ObjectMap;"
      )}
   )
   private Int2ObjectMap<?> velorium$linkByName(
      List<InterfaceVariable> variables, String stage, ShaderType type, Operation<Int2ObjectMap<?>> original, @Local(argsOnly = true) RenderPipeline pipeline
   ) {
      if (!stage.startsWith("velorium")) {
         return (Int2ObjectMap<?>)original.call(new Object[]{variables, stage, type});
      } else {
         boolean hasGeometry = pipeline != null && GeometryStage.has(pipeline);
         if (!hasGeometry) {
            if (type == ShaderType.VERTEX) {
               Map<String, Integer> written = new HashMap<>();

               for (InterfaceVariable output : variables) {
                  written.put(output.name(), output.location());
               }

               VELORIUM$WRITTEN.set(written);
               return (Int2ObjectMap<?>)original.call(new Object[]{variables, stage, type});
            } else {
               Map<String, Integer> written = VELORIUM$WRITTEN.get();
               VELORIUM$WRITTEN.remove();
               if (written == null) {
                  return (Int2ObjectMap<?>)original.call(new Object[]{variables, stage, type});
               } else {
                  int maxLoc = -1;

                  for (int loc : written.values()) {
                     if (loc > maxLoc) {
                        maxLoc = loc;
                     }
                  }

                  for (InterfaceVariable input : variables) {
                     if (input.location() > maxLoc) {
                        maxLoc = input.location();
                     }
                  }

                  int tempBase = maxLoc + 100;

                  for (int i = 0; i < variables.size(); i++) {
                     variables.get(i).location(tempBase + i);
                  }

                  List<InterfaceVariable> matched = new ArrayList<>();

                  for (InterfaceVariable inputx : variables) {
                     Integer location = written.get(inputx.name());
                     if (location != null) {
                        inputx.location(location);
                        matched.add(inputx);
                     } else {
                        inputx.location(++maxLoc);
                     }
                  }

                  return (Int2ObjectMap<?>)original.call(new Object[]{matched, stage, type});
               }
            }
         } else if (type == ShaderType.VERTEX) {
            Map<String, Integer> vertexWritten = new HashMap<>();
            int maxLoc = -1;

            for (InterfaceVariable output : variables) {
               vertexWritten.put(output.name(), output.location());
               if (output.location() > maxLoc) {
                  maxLoc = output.location();
               }
            }

            SpvModule geometryModule = GeometryStage.begin(pipeline);
            if (geometryModule != null) {
               try {
                  List<InterfaceVariable> geomInputs = geometryModule.reflect().inputs();

                  for (InterfaceVariable geomIn : geomInputs) {
                     if (geomIn.location() > maxLoc) {
                        maxLoc = geomIn.location();
                     }
                  }

                  int tempBase = maxLoc + 100;

                  for (int i = 0; i < geomInputs.size(); i++) {
                     geomInputs.get(i).location(tempBase + i);
                  }

                  for (InterfaceVariable geomInx : geomInputs) {
                     Integer locx = vertexWritten.get(geomInx.name());
                     if (locx != null) {
                        geomInx.location(locx);
                     } else {
                        geomInx.location(++maxLoc);
                     }
                  }

                  Map<String, Integer> geomWritten = new HashMap<>();

                  for (InterfaceVariable geomOut : geometryModule.reflect().outputs()) {
                     geomWritten.put(geomOut.name(), geomOut.location());
                  }

                  VELORIUM$GEOMETRY_WRITTEN.set(geomWritten);
               } catch (Exception var15) {
                  Velorium.logger().error("Failed to link geometry shader for {}: {}", stage, var15.getMessage());
               }
            }

            return (Int2ObjectMap<?>)original.call(new Object[]{variables, stage, type});
         } else {
            Map<String, Integer> geomWritten = VELORIUM$GEOMETRY_WRITTEN.get();
            VELORIUM$GEOMETRY_WRITTEN.remove();
            if (geomWritten != null) {
               int maxLoc = -1;

               for (int locx : geomWritten.values()) {
                  if (locx > maxLoc) {
                     maxLoc = locx;
                  }
               }

               for (InterfaceVariable inputxx : variables) {
                  if (inputxx.location() > maxLoc) {
                     maxLoc = inputxx.location();
                  }
               }

               int tempBase = maxLoc + 100;

               for (int i = 0; i < variables.size(); i++) {
                  variables.get(i).location(tempBase + i);
               }

               for (InterfaceVariable inputxxx : variables) {
                  Integer location = geomWritten.get(inputxxx.name());
                  if (location != null) {
                     inputxxx.location(location);
                  } else {
                     inputxxx.location(++maxLoc);
                  }
               }
            }

            return Int2ObjectMaps.emptyMap();
         }
      }
   }

   @Inject(
      method = {"generateBackendCreateInfo"},
      at = {@At("RETURN")},
      cancellable = true,
      require = 1
   )
   private void velorium$rebindGeometryDescriptors(
      RenderPipeline pipeline,
      ShaderSource shaderSource,
      ReferenceArrayList<Shader> shaderCreateInfos,
      Object2IntOpenHashMap<String> uniformBindings,
      CallbackInfoReturnable<CreateInfo> cir
   ) {
      if (pipeline != null && GeometryStage.has(pipeline)) {
         CreateInfo createInfo = (CreateInfo)cir.getReturnValue();
         if (createInfo != null) {
            SpvModule geometryModule = GeometryStage.current(pipeline);
            if (geometryModule != null) {
               try {
                  List<UniformDescription> declared = BindGroupLayout.flattenUniforms(pipeline.getBindGroupLayouts());
                  Map<String, UniformDescription> declaredByName = new HashMap<>();

                  for (UniformDescription u : declared) {
                     declaredByName.put(u.name(), u);
                  }

                  List<UniformDescription> newUniforms = new ArrayList<>(createInfo.uniforms());

                  for (Descriptor descriptor : geometryModule.reflect().descriptors()) {
                     String name = descriptor.name();
                     UniformDescription uniformDesc = declaredByName.get(name);
                     if (uniformDesc == null) {
                        Velorium.logger().warn("Geometry shader in {} declared unknown uniform {}", pipeline.getLocation(), name);
                     } else {
                        int binding;
                        if (uniformBindings.containsKey(name)) {
                           binding = uniformBindings.getInt(name);
                        } else {
                           binding = uniformBindings.size();
                           uniformBindings.put(name, binding);
                        }

                        while (newUniforms.size() <= binding) {
                           newUniforms.add(null);
                        }

                        if (newUniforms.get(binding) == null) {
                           newUniforms.set(binding, new UniformDescription(uniformDesc.name(), uniformDesc.type(), uniformDesc.gpuFormat()));
                        }

                        descriptor.binding(binding);
                        descriptor.descriptorSetIndex(0);
                     }
                  }

                  CreateInfo updated = new CreateInfo(
                     createInfo.name(),
                     createInfo.shaders(),
                     createInfo.vertexBuffers(),
                     createInfo.attribBindings(),
                     Collections.unmodifiableList(newUniforms),
                     createInfo.pushConstantsSize(),
                     createInfo.depthStencilState(),
                     createInfo.polygonMode(),
                     createInfo.cull(),
                     createInfo.colorTargetStates(),
                     createInfo.primitiveTopology()
                  );
                  cir.setReturnValue(updated);
               } catch (Exception var16) {
                  Velorium.logger()
                     .error("Failed to rebind geometry shader descriptors for {}: {}", new Object[]{pipeline.getLocation(), var16.getMessage(), var16});
               }
            }
         }
      }
   }
}
