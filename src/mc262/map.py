#!/usr/bin/env python3
# Velorium 26.2 rebind: mechanically maps the 26.3 RenderPearl type surface
# onto the 26.2 Blaze3D classes Mojang extracted it from. Applied to a COPY
# of src/main/java; files whose 26.2 form cannot be produced mechanically
# are overlaid afterwards from src/mc26.2/java (see assemble-262.sh).
# Both the dotted form (imports, code) and the internal slash form (mixin
# target strings, descriptors) are rewritten.
import os, shutil, sys

PAIRS = [
    ("com.mojang.renderpearl.api.buffers.GpuBufferSlice", "com.mojang.blaze3d.buffers.GpuBufferSlice"),
    ("com.mojang.renderpearl.api.buffers.GpuBuffer", "com.mojang.blaze3d.buffers.GpuBuffer"),
    ("com.mojang.renderpearl.api.buffers.TransientMemory", "com.mojang.blaze3d.systems.TransientMemory"),
    ("com.mojang.renderpearl.api.commands.CommandEncoder", "com.mojang.blaze3d.systems.CommandEncoder"),
    ("com.mojang.renderpearl.api.commands.GpuFence", "com.mojang.blaze3d.buffers.GpuFence"),
    ("com.mojang.renderpearl.api.commands.GpuQueryPool", "com.mojang.blaze3d.systems.GpuQueryPool"),
    ("com.mojang.renderpearl.api.commands.GpuQuery", "com.mojang.blaze3d.systems.GpuQuery"),
    ("com.mojang.renderpearl.api.commands.RenderPassDescriptor", "com.mojang.blaze3d.systems.RenderPassDescriptor"),
    ("com.mojang.renderpearl.api.commands.RenderPass", "com.mojang.blaze3d.systems.RenderPass"),
    ("com.mojang.renderpearl.api.device.BackendCreationException", "com.mojang.blaze3d.systems.BackendCreationException"),
    ("com.mojang.renderpearl.api.device.DeviceFeatures", "com.mojang.blaze3d.systems.DeviceFeatures"),
    ("com.mojang.renderpearl.api.device.DeviceInfo", "com.mojang.blaze3d.systems.DeviceInfo"),
    ("com.mojang.renderpearl.api.device.DeviceLimits", "com.mojang.blaze3d.systems.DeviceLimits"),
    ("com.mojang.renderpearl.api.device.DeviceType", "com.mojang.blaze3d.systems.DeviceType"),
    ("com.mojang.renderpearl.api.device.GpuBackend", "com.mojang.blaze3d.systems.GpuBackend"),
    ("com.mojang.renderpearl.api.device.GpuDebugOptions", "com.mojang.blaze3d.shaders.GpuDebugOptions"),
    ("com.mojang.renderpearl.api.device.GpuDeviceLossException", "com.mojang.blaze3d.GpuDeviceLossException"),
    ("com.mojang.renderpearl.api.device.GpuDevice", "com.mojang.blaze3d.systems.GpuDevice"),
    ("com.mojang.renderpearl.api.device.GpuOutOfMemoryException", "com.mojang.blaze3d.GpuOutOfMemoryException"),
    ("com.mojang.renderpearl.api.device.GpuSurface", "com.mojang.blaze3d.systems.GpuSurface"),
    ("com.mojang.renderpearl.api.device.HintsAndWorkarounds", "com.mojang.blaze3d.systems.HintsAndWorkarounds"),
    ("com.mojang.renderpearl.api.device.SurfaceException", "com.mojang.blaze3d.systems.SurfaceException"),
    ("com.mojang.renderpearl.api.pipeline.BindGroupLayout", "com.mojang.blaze3d.pipeline.BindGroupLayout"),
    ("com.mojang.renderpearl.api.pipeline.BlendEquation", "com.mojang.blaze3d.pipeline.BlendEquation"),
    ("com.mojang.renderpearl.api.pipeline.BlendFactor", "com.mojang.blaze3d.platform.BlendFactor"),
    ("com.mojang.renderpearl.api.pipeline.BlendFunction", "com.mojang.blaze3d.pipeline.BlendFunction"),
    ("com.mojang.renderpearl.api.pipeline.BlendOp", "com.mojang.blaze3d.platform.BlendOp"),
    ("com.mojang.renderpearl.api.pipeline.ColorTargetState", "com.mojang.blaze3d.pipeline.ColorTargetState"),
    ("com.mojang.renderpearl.api.pipeline.CompareOp", "com.mojang.blaze3d.platform.CompareOp"),
    ("com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline", "com.mojang.blaze3d.pipeline.CompiledRenderPipeline"),
    ("com.mojang.renderpearl.api.pipeline.DepthStencilState", "com.mojang.blaze3d.pipeline.DepthStencilState"),
    ("com.mojang.renderpearl.api.pipeline.IndexType", "com.mojang.blaze3d.IndexType"),
    ("com.mojang.renderpearl.api.pipeline.PolygonMode", "com.mojang.blaze3d.platform.PolygonMode"),
    ("com.mojang.renderpearl.api.pipeline.PrimitiveTopology", "com.mojang.blaze3d.PrimitiveTopology"),
    ("com.mojang.renderpearl.api.pipeline.RenderPipeline", "com.mojang.blaze3d.pipeline.RenderPipeline"),
    ("com.mojang.renderpearl.api.pipeline.ShaderSource", "com.mojang.blaze3d.shaders.ShaderSource"),
    ("com.mojang.renderpearl.api.pipeline.ShaderType", "com.mojang.blaze3d.shaders.ShaderType"),
    ("com.mojang.renderpearl.api.pipeline.UniformType", "com.mojang.blaze3d.shaders.UniformType"),
    ("com.mojang.renderpearl.api.textures.AddressMode", "com.mojang.blaze3d.textures.AddressMode"),
    ("com.mojang.renderpearl.api.textures.FilterMode", "com.mojang.blaze3d.textures.FilterMode"),
    ("com.mojang.renderpearl.api.textures.GpuSampler", "com.mojang.blaze3d.textures.GpuSampler"),
    ("com.mojang.renderpearl.api.textures.GpuTextureView", "com.mojang.blaze3d.textures.GpuTextureView"),
    ("com.mojang.renderpearl.api.textures.GpuTexture", "com.mojang.blaze3d.textures.GpuTexture"),
    ("com.mojang.renderpearl.api.vertex.VertexFormatElement", "com.mojang.blaze3d.vertex.VertexFormatElement"),
    ("com.mojang.renderpearl.api.vertex.VertexFormat", "com.mojang.blaze3d.vertex.VertexFormat"),
    ("com.mojang.renderpearl.api.GpuFormat", "com.mojang.blaze3d.GpuFormat"),
    ("com.mojang.renderpearl.backend.api.CommandEncoderBackend", "com.mojang.blaze3d.systems.CommandEncoderBackend"),
    ("com.mojang.renderpearl.backend.api.GpuDeviceBackend", "com.mojang.blaze3d.systems.GpuDeviceBackend"),
    ("com.mojang.renderpearl.backend.api.GpuSurfaceBackend", "com.mojang.blaze3d.systems.GpuSurfaceBackend"),
    ("com.mojang.renderpearl.backend.api.RenderPassBackend", "com.mojang.blaze3d.systems.RenderPassBackend"),
    ("com.mojang.renderpearl.frontend.shaders.GlslCompiler", "com.mojang.blaze3d.vulkan.glsl.GlslCompiler"),
    ("com.mojang.renderpearl.frontend.FrontendCommandEncoder", "com.mojang.blaze3d.systems.CommandEncoder"),
    ("com.mojang.renderpearl.frontend.FrontendGpuDevice", "com.mojang.blaze3d.systems.GpuDevice"),
    ("com.mojang.renderpearl.frontend.FrontendRenderPass", "com.mojang.blaze3d.systems.RenderPass"),
    ("com.mojang.renderpearl.util.ShaderCompileException", "com.mojang.blaze3d.vulkan.glsl.ShaderCompileException"),
    # prefix rules last (backend implementation packages kept their layout)
    ("com.mojang.renderpearl.backend.vulkan", "com.mojang.blaze3d.vulkan"),
    ("com.mojang.renderpearl.backend.opengl", "com.mojang.blaze3d.opengl"),
]

REPLACEMENTS = []
for a, b in PAIRS:
    REPLACEMENTS.append((a, b))
    REPLACEMENTS.append((a.replace('.', '/'), b.replace('.', '/')))

def rebind_text(text):
    for a, b in REPLACEMENTS:
        text = text.replace(a, b)
    return text

def main(src, dst):
    if os.path.exists(dst):
        shutil.rmtree(dst)
    changed = 0
    for root, dirs, files in os.walk(src):
        for f in files:
            sp = os.path.join(root, f)
            rel = os.path.relpath(sp, src)
            dp = os.path.join(dst, rel)
            os.makedirs(os.path.dirname(dp), exist_ok=True)
            if f.endswith('.java'):
                text = open(sp, encoding='utf-8').read()
                new = rebind_text(text)
                if new != text:
                    changed += 1
                open(dp, 'w', encoding='utf-8').write(new)
            else:
                shutil.copy2(sp, dp)
    print(f'rebound tree written to {dst} ({changed} java files changed)')

if __name__ == '__main__':
    main(sys.argv[1], sys.argv[2])
