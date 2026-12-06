package dev.velorium.render;

import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice.MappedView;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.device.GpuDeviceLossException;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.ShaderSource;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import com.mojang.renderpearl.api.pipeline.RenderPipeline.Snippet;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.velorium.Velorium;
import dev.velorium.mixin.access.LevelRendererOutlineAccessor;
import dev.velorium.mixin.access.RenderTargetAccessor;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.MappableRingBuffer;
import net.minecraft.resources.Identifier;

public final class RenderScale {
   private static final int SMALLEST = 25;
   private static final int WHOLE = 100;
   private static final String UPSCALE_LABEL = "Velorium upscale";
   private static final String SHARPEN_LABEL = "Velorium sharpen";
   private static final String SAMPLER = "InSampler";
   private static final int VERTICES = 6;
   private static final float[] QUAD = new float[]{
      0.0F,
      0.0F,
      0.0F,
      0.0F,
      0.0F,
      1.0F,
      0.0F,
      0.0F,
      1.0F,
      0.0F,
      1.0F,
      1.0F,
      0.0F,
      1.0F,
      1.0F,
      0.0F,
      0.0F,
      0.0F,
      0.0F,
      0.0F,
      1.0F,
      1.0F,
      0.0F,
      1.0F,
      1.0F,
      0.0F,
      1.0F,
      0.0F,
      0.0F,
      1.0F
   };
   private static final GpuFormat FORMAT = GpuFormat.RGBA8_UNORM;
   private static final Identifier VERTEX_ID = Identifier.fromNamespaceAndPath("velorium", "scale/upscale_vertex");
   private static final Identifier UPSCALE_ID = Identifier.fromNamespaceAndPath("velorium", "scale/upscale_fragment");
   private static final Identifier SHARPEN_ID = Identifier.fromNamespaceAndPath("velorium", "scale/sharpen_fragment");
   private static final Identifier BLIT_ID = Identifier.fromNamespaceAndPath("velorium", "scale/blit_fragment");
   private static final String VERTEX = "#version 460 core\n\nin vec3 Position;\nin vec2 UV0;\n\nout vec2 ofTexCoord;\n\nvoid main() {\n\tofTexCoord = UV0;\n\tgl_Position = vec4(Position.xy * 2.0 - 1.0, 0.0, 1.0);\n}\n";
   private static final String UPSCALE = "#version 460 core\n\nuniform sampler2D InSampler;\n\nin vec2 ofTexCoord;\n\nlayout(location = 0) out vec4 ofFragData0;\n\nfloat aRcp(float x) {\n\treturn uintBitsToFloat(0x7ef07ebbu - floatBitsToUint(x));\n}\n\nfloat aRsq(float x) {\n\treturn uintBitsToFloat(0x5f347d74u - (floatBitsToUint(x) >> 1));\n}\n\nvoid easuTap(inout vec3 colour, inout float weight, vec2 off, vec2 dir, vec2 len,\n\t\tfloat lob, float clp, vec3 c) {\n\tvec2 v = vec2(off.x * dir.x + off.y * dir.y, off.x * -dir.y + off.y * dir.x) * len;\n\tfloat d2 = min(dot(v, v), clp);\n\tfloat wB = (2.0 / 5.0) * d2 - 1.0;\n\tfloat wA = lob * d2 - 1.0;\n\twB *= wB;\n\twA *= wA;\n\twB = (25.0 / 16.0) * wB - (25.0 / 16.0 - 1.0);\n\tfloat w = wB * wA;\n\tcolour += c * w;\n\tweight += w;\n}\n\nvoid easuSet(inout vec2 dir, inout float len, float w,\n\t\tfloat lA, float lB, float lC, float lD, float lE) {\n\tfloat lenX = max(abs(lD - lC), abs(lC - lB));\n\tfloat dirX = lD - lB;\n\tdir.x += dirX * w;\n\tlenX = clamp(abs(dirX) * aRcp(lenX), 0.0, 1.0);\n\tlen += lenX * lenX * w;\n\tfloat lenY = max(abs(lE - lC), abs(lC - lA));\n\tfloat dirY = lE - lA;\n\tdir.y += dirY * w;\n\tlenY = clamp(abs(dirY) * aRcp(lenY), 0.0, 1.0);\n\tlen += lenY * lenY * w;\n}\n\nvoid main() {\n\tvec2 inputSize = vec2(textureSize(InSampler, 0));\n\tvec2 texel = 1.0 / inputSize;\n\tvec2 pp = ofTexCoord * inputSize - 0.5;\n\tvec2 fp = floor(pp);\n\tpp -= fp;\n\t// The 12-tap footprint, gathered four texels at a time:\n\t//    b c\n\t//  e f g h\n\t//  i j k l\n\t//    n o\n\tvec2 p0 = (fp + vec2(1.0, -1.0)) * texel;\n\tvec2 p1 = p0 + vec2(-1.0, 2.0) * texel;\n\tvec2 p2 = p0 + vec2(1.0, 2.0) * texel;\n\tvec2 p3 = p0 + vec2(0.0, 4.0) * texel;\n\tvec4 bczzR = textureGather(InSampler, p0, 0);\n\tvec4 bczzG = textureGather(InSampler, p0, 1);\n\tvec4 bczzB = textureGather(InSampler, p0, 2);\n\tvec4 ijfeR = textureGather(InSampler, p1, 0);\n\tvec4 ijfeG = textureGather(InSampler, p1, 1);\n\tvec4 ijfeB = textureGather(InSampler, p1, 2);\n\tvec4 klhgR = textureGather(InSampler, p2, 0);\n\tvec4 klhgG = textureGather(InSampler, p2, 1);\n\tvec4 klhgB = textureGather(InSampler, p2, 2);\n\tvec4 zzonR = textureGather(InSampler, p3, 0);\n\tvec4 zzonG = textureGather(InSampler, p3, 1);\n\tvec4 zzonB = textureGather(InSampler, p3, 2);\n\tvec4 bczzL = bczzB * 0.5 + (bczzR * 0.5 + bczzG);\n\tvec4 ijfeL = ijfeB * 0.5 + (ijfeR * 0.5 + ijfeG);\n\tvec4 klhgL = klhgB * 0.5 + (klhgR * 0.5 + klhgG);\n\tvec4 zzonL = zzonB * 0.5 + (zzonR * 0.5 + zzonG);\n\tfloat bL = bczzL.x;\n\tfloat cL = bczzL.y;\n\tfloat iL = ijfeL.x;\n\tfloat jL = ijfeL.y;\n\tfloat fL = ijfeL.z;\n\tfloat eL = ijfeL.w;\n\tfloat kL = klhgL.x;\n\tfloat lL = klhgL.y;\n\tfloat hL = klhgL.z;\n\tfloat gL = klhgL.w;\n\tfloat oL = zzonL.z;\n\tfloat nL = zzonL.w;\n\tvec2 dir = vec2(0.0);\n\tfloat len = 0.0;\n\teasuSet(dir, len, (1.0 - pp.x) * (1.0 - pp.y), bL, eL, fL, gL, jL);\n\teasuSet(dir, len, pp.x * (1.0 - pp.y), cL, fL, gL, hL, kL);\n\teasuSet(dir, len, (1.0 - pp.x) * pp.y, fL, iL, jL, kL, nL);\n\teasuSet(dir, len, pp.x * pp.y, gL, jL, kL, lL, oL);\n\tfloat dirR = dot(dir, dir);\n\tbool zro = dirR < (1.0 / 32768.0);\n\tdirR = zro ? 1.0 : aRsq(dirR);\n\tdir.x = zro ? 1.0 : dir.x;\n\tdir *= dirR;\n\tlen = len * 0.5;\n\tlen *= len;\n\tfloat stretch = dot(dir, dir) * aRcp(max(abs(dir.x), abs(dir.y)));\n\tvec2 len2 = vec2(1.0 + (stretch - 1.0) * len, 1.0 - 0.5 * len);\n\tfloat lob = 0.5 + ((1.0 / 4.0 - 0.04) - 0.5) * len;\n\tfloat clp = aRcp(lob);\n\tvec3 min4 = min(min(vec3(ijfeR.z, ijfeG.z, ijfeB.z), vec3(klhgR.w, klhgG.w, klhgB.w)),\n\t\t\tmin(vec3(ijfeR.y, ijfeG.y, ijfeB.y), vec3(klhgR.x, klhgG.x, klhgB.x)));\n\tvec3 max4 = max(max(vec3(ijfeR.z, ijfeG.z, ijfeB.z), vec3(klhgR.w, klhgG.w, klhgB.w)),\n\t\t\tmax(vec3(ijfeR.y, ijfeG.y, ijfeB.y), vec3(klhgR.x, klhgG.x, klhgB.x)));\n\tvec3 colour = vec3(0.0);\n\tfloat weight = 0.0;\n\teasuTap(colour, weight, vec2(0.0, -1.0) - pp, dir, len2, lob, clp, vec3(bczzR.x, bczzG.x, bczzB.x));\n\teasuTap(colour, weight, vec2(1.0, -1.0) - pp, dir, len2, lob, clp, vec3(bczzR.y, bczzG.y, bczzB.y));\n\teasuTap(colour, weight, vec2(-1.0, 1.0) - pp, dir, len2, lob, clp, vec3(ijfeR.x, ijfeG.x, ijfeB.x));\n\teasuTap(colour, weight, vec2(0.0, 1.0) - pp, dir, len2, lob, clp, vec3(ijfeR.y, ijfeG.y, ijfeB.y));\n\teasuTap(colour, weight, vec2(0.0, 0.0) - pp, dir, len2, lob, clp, vec3(ijfeR.z, ijfeG.z, ijfeB.z));\n\teasuTap(colour, weight, vec2(-1.0, 0.0) - pp, dir, len2, lob, clp, vec3(ijfeR.w, ijfeG.w, ijfeB.w));\n\teasuTap(colour, weight, vec2(1.0, 1.0) - pp, dir, len2, lob, clp, vec3(klhgR.x, klhgG.x, klhgB.x));\n\teasuTap(colour, weight, vec2(2.0, 1.0) - pp, dir, len2, lob, clp, vec3(klhgR.y, klhgG.y, klhgB.y));\n\teasuTap(colour, weight, vec2(2.0, 0.0) - pp, dir, len2, lob, clp, vec3(klhgR.z, klhgG.z, klhgB.z));\n\teasuTap(colour, weight, vec2(1.0, 0.0) - pp, dir, len2, lob, clp, vec3(klhgR.w, klhgG.w, klhgB.w));\n\teasuTap(colour, weight, vec2(1.0, 2.0) - pp, dir, len2, lob, clp, vec3(zzonR.z, zzonG.z, zzonB.z));\n\teasuTap(colour, weight, vec2(0.0, 2.0) - pp, dir, len2, lob, clp, vec3(zzonR.w, zzonG.w, zzonB.w));\n\tofFragData0 = vec4(min(max4, max(min4, colour * (1.0 / weight))), 1.0);\n}\n";
   private static final String SHARPEN = "#version 460 core\n\nuniform sampler2D InSampler;\n\nlayout(std140) uniform OfSharpen {\n\tfloat of_Strength;\n};\n\nin vec2 ofTexCoord;\n\nlayout(location = 0) out vec4 ofFragData0;\n\nvoid main() {\n\tivec2 last = textureSize(InSampler, 0) - 1;\n\tivec2 sp = ivec2(gl_FragCoord.xy);\n\t// The cross of taps:\n\t//    b\n\t//  d e f\n\t//    h\n\tvec3 b = texelFetch(InSampler, clamp(sp + ivec2(0, -1), ivec2(0), last), 0).rgb;\n\tvec3 d = texelFetch(InSampler, clamp(sp + ivec2(-1, 0), ivec2(0), last), 0).rgb;\n\tvec3 e = texelFetch(InSampler, clamp(sp, ivec2(0), last), 0).rgb;\n\tvec3 f = texelFetch(InSampler, clamp(sp + ivec2(1, 0), ivec2(0), last), 0).rgb;\n\tvec3 h = texelFetch(InSampler, clamp(sp + ivec2(0, 1), ivec2(0), last), 0).rgb;\n\tvec3 mn4 = min(min(b, d), min(f, h));\n\tvec3 mx4 = max(max(b, d), max(f, h));\n\tvec3 hitMin = min(mn4, e) / (4.0 * mx4);\n\tvec3 hitMax = (1.0 - max(mx4, e)) / (4.0 * mn4 - 4.0);\n\tvec3 lobes = max(-hitMin, hitMax);\n\tfloat lobe = max(-(0.25 - 1.0 / 16.0),\n\t\t\tmin(max(lobes.r, max(lobes.g, lobes.b)), 0.0)) * of_Strength;\n\tfloat weight = 1.0 / (4.0 * lobe + 1.0);\n\tofFragData0 = vec4((lobe * (b + d + f + h) + e) * weight, 1.0);\n}\n";
   private static final String BLIT = "#version 460 core\n\nuniform sampler2D InSampler;\n\nin vec2 ofTexCoord;\n\nlayout(location = 0) out vec4 ofFragData0;\n\nvoid main() {\n\tofFragData0 = vec4(texture(InSampler, ofTexCoord).rgb, 1.0);\n}\n";
   private static final ShaderSource SOURCE = GraphicsApi.source(
      (id, type) -> {
         if (type == ShaderType.FRAGMENT) {
            if (UPSCALE_ID.equals(id)) {
               return "#version 460 core\n\nuniform sampler2D InSampler;\n\nin vec2 ofTexCoord;\n\nlayout(location = 0) out vec4 ofFragData0;\n\nfloat aRcp(float x) {\n\treturn uintBitsToFloat(0x7ef07ebbu - floatBitsToUint(x));\n}\n\nfloat aRsq(float x) {\n\treturn uintBitsToFloat(0x5f347d74u - (floatBitsToUint(x) >> 1));\n}\n\nvoid easuTap(inout vec3 colour, inout float weight, vec2 off, vec2 dir, vec2 len,\n\t\tfloat lob, float clp, vec3 c) {\n\tvec2 v = vec2(off.x * dir.x + off.y * dir.y, off.x * -dir.y + off.y * dir.x) * len;\n\tfloat d2 = min(dot(v, v), clp);\n\tfloat wB = (2.0 / 5.0) * d2 - 1.0;\n\tfloat wA = lob * d2 - 1.0;\n\twB *= wB;\n\twA *= wA;\n\twB = (25.0 / 16.0) * wB - (25.0 / 16.0 - 1.0);\n\tfloat w = wB * wA;\n\tcolour += c * w;\n\tweight += w;\n}\n\nvoid easuSet(inout vec2 dir, inout float len, float w,\n\t\tfloat lA, float lB, float lC, float lD, float lE) {\n\tfloat lenX = max(abs(lD - lC), abs(lC - lB));\n\tfloat dirX = lD - lB;\n\tdir.x += dirX * w;\n\tlenX = clamp(abs(dirX) * aRcp(lenX), 0.0, 1.0);\n\tlen += lenX * lenX * w;\n\tfloat lenY = max(abs(lE - lC), abs(lC - lA));\n\tfloat dirY = lE - lA;\n\tdir.y += dirY * w;\n\tlenY = clamp(abs(dirY) * aRcp(lenY), 0.0, 1.0);\n\tlen += lenY * lenY * w;\n}\n\nvoid main() {\n\tvec2 inputSize = vec2(textureSize(InSampler, 0));\n\tvec2 texel = 1.0 / inputSize;\n\tvec2 pp = ofTexCoord * inputSize - 0.5;\n\tvec2 fp = floor(pp);\n\tpp -= fp;\n\t// The 12-tap footprint, gathered four texels at a time:\n\t//    b c\n\t//  e f g h\n\t//  i j k l\n\t//    n o\n\tvec2 p0 = (fp + vec2(1.0, -1.0)) * texel;\n\tvec2 p1 = p0 + vec2(-1.0, 2.0) * texel;\n\tvec2 p2 = p0 + vec2(1.0, 2.0) * texel;\n\tvec2 p3 = p0 + vec2(0.0, 4.0) * texel;\n\tvec4 bczzR = textureGather(InSampler, p0, 0);\n\tvec4 bczzG = textureGather(InSampler, p0, 1);\n\tvec4 bczzB = textureGather(InSampler, p0, 2);\n\tvec4 ijfeR = textureGather(InSampler, p1, 0);\n\tvec4 ijfeG = textureGather(InSampler, p1, 1);\n\tvec4 ijfeB = textureGather(InSampler, p1, 2);\n\tvec4 klhgR = textureGather(InSampler, p2, 0);\n\tvec4 klhgG = textureGather(InSampler, p2, 1);\n\tvec4 klhgB = textureGather(InSampler, p2, 2);\n\tvec4 zzonR = textureGather(InSampler, p3, 0);\n\tvec4 zzonG = textureGather(InSampler, p3, 1);\n\tvec4 zzonB = textureGather(InSampler, p3, 2);\n\tvec4 bczzL = bczzB * 0.5 + (bczzR * 0.5 + bczzG);\n\tvec4 ijfeL = ijfeB * 0.5 + (ijfeR * 0.5 + ijfeG);\n\tvec4 klhgL = klhgB * 0.5 + (klhgR * 0.5 + klhgG);\n\tvec4 zzonL = zzonB * 0.5 + (zzonR * 0.5 + zzonG);\n\tfloat bL = bczzL.x;\n\tfloat cL = bczzL.y;\n\tfloat iL = ijfeL.x;\n\tfloat jL = ijfeL.y;\n\tfloat fL = ijfeL.z;\n\tfloat eL = ijfeL.w;\n\tfloat kL = klhgL.x;\n\tfloat lL = klhgL.y;\n\tfloat hL = klhgL.z;\n\tfloat gL = klhgL.w;\n\tfloat oL = zzonL.z;\n\tfloat nL = zzonL.w;\n\tvec2 dir = vec2(0.0);\n\tfloat len = 0.0;\n\teasuSet(dir, len, (1.0 - pp.x) * (1.0 - pp.y), bL, eL, fL, gL, jL);\n\teasuSet(dir, len, pp.x * (1.0 - pp.y), cL, fL, gL, hL, kL);\n\teasuSet(dir, len, (1.0 - pp.x) * pp.y, fL, iL, jL, kL, nL);\n\teasuSet(dir, len, pp.x * pp.y, gL, jL, kL, lL, oL);\n\tfloat dirR = dot(dir, dir);\n\tbool zro = dirR < (1.0 / 32768.0);\n\tdirR = zro ? 1.0 : aRsq(dirR);\n\tdir.x = zro ? 1.0 : dir.x;\n\tdir *= dirR;\n\tlen = len * 0.5;\n\tlen *= len;\n\tfloat stretch = dot(dir, dir) * aRcp(max(abs(dir.x), abs(dir.y)));\n\tvec2 len2 = vec2(1.0 + (stretch - 1.0) * len, 1.0 - 0.5 * len);\n\tfloat lob = 0.5 + ((1.0 / 4.0 - 0.04) - 0.5) * len;\n\tfloat clp = aRcp(lob);\n\tvec3 min4 = min(min(vec3(ijfeR.z, ijfeG.z, ijfeB.z), vec3(klhgR.w, klhgG.w, klhgB.w)),\n\t\t\tmin(vec3(ijfeR.y, ijfeG.y, ijfeB.y), vec3(klhgR.x, klhgG.x, klhgB.x)));\n\tvec3 max4 = max(max(vec3(ijfeR.z, ijfeG.z, ijfeB.z), vec3(klhgR.w, klhgG.w, klhgB.w)),\n\t\t\tmax(vec3(ijfeR.y, ijfeG.y, ijfeB.y), vec3(klhgR.x, klhgG.x, klhgB.x)));\n\tvec3 colour = vec3(0.0);\n\tfloat weight = 0.0;\n\teasuTap(colour, weight, vec2(0.0, -1.0) - pp, dir, len2, lob, clp, vec3(bczzR.x, bczzG.x, bczzB.x));\n\teasuTap(colour, weight, vec2(1.0, -1.0) - pp, dir, len2, lob, clp, vec3(bczzR.y, bczzG.y, bczzB.y));\n\teasuTap(colour, weight, vec2(-1.0, 1.0) - pp, dir, len2, lob, clp, vec3(ijfeR.x, ijfeG.x, ijfeB.x));\n\teasuTap(colour, weight, vec2(0.0, 1.0) - pp, dir, len2, lob, clp, vec3(ijfeR.y, ijfeG.y, ijfeB.y));\n\teasuTap(colour, weight, vec2(0.0, 0.0) - pp, dir, len2, lob, clp, vec3(ijfeR.z, ijfeG.z, ijfeB.z));\n\teasuTap(colour, weight, vec2(-1.0, 0.0) - pp, dir, len2, lob, clp, vec3(ijfeR.w, ijfeG.w, ijfeB.w));\n\teasuTap(colour, weight, vec2(1.0, 1.0) - pp, dir, len2, lob, clp, vec3(klhgR.x, klhgG.x, klhgB.x));\n\teasuTap(colour, weight, vec2(2.0, 1.0) - pp, dir, len2, lob, clp, vec3(klhgR.y, klhgG.y, klhgB.y));\n\teasuTap(colour, weight, vec2(2.0, 0.0) - pp, dir, len2, lob, clp, vec3(klhgR.z, klhgG.z, klhgB.z));\n\teasuTap(colour, weight, vec2(1.0, 0.0) - pp, dir, len2, lob, clp, vec3(klhgR.w, klhgG.w, klhgB.w));\n\teasuTap(colour, weight, vec2(1.0, 2.0) - pp, dir, len2, lob, clp, vec3(zzonR.z, zzonG.z, zzonB.z));\n\teasuTap(colour, weight, vec2(0.0, 2.0) - pp, dir, len2, lob, clp, vec3(zzonR.w, zzonG.w, zzonB.w));\n\tofFragData0 = vec4(min(max4, max(min4, colour * (1.0 / weight))), 1.0);\n}\n";
            } else if (SHARPEN_ID.equals(id)) {
               return "#version 460 core\n\nuniform sampler2D InSampler;\n\nlayout(std140) uniform OfSharpen {\n\tfloat of_Strength;\n};\n\nin vec2 ofTexCoord;\n\nlayout(location = 0) out vec4 ofFragData0;\n\nvoid main() {\n\tivec2 last = textureSize(InSampler, 0) - 1;\n\tivec2 sp = ivec2(gl_FragCoord.xy);\n\t// The cross of taps:\n\t//    b\n\t//  d e f\n\t//    h\n\tvec3 b = texelFetch(InSampler, clamp(sp + ivec2(0, -1), ivec2(0), last), 0).rgb;\n\tvec3 d = texelFetch(InSampler, clamp(sp + ivec2(-1, 0), ivec2(0), last), 0).rgb;\n\tvec3 e = texelFetch(InSampler, clamp(sp, ivec2(0), last), 0).rgb;\n\tvec3 f = texelFetch(InSampler, clamp(sp + ivec2(1, 0), ivec2(0), last), 0).rgb;\n\tvec3 h = texelFetch(InSampler, clamp(sp + ivec2(0, 1), ivec2(0), last), 0).rgb;\n\tvec3 mn4 = min(min(b, d), min(f, h));\n\tvec3 mx4 = max(max(b, d), max(f, h));\n\tvec3 hitMin = min(mn4, e) / (4.0 * mx4);\n\tvec3 hitMax = (1.0 - max(mx4, e)) / (4.0 * mn4 - 4.0);\n\tvec3 lobes = max(-hitMin, hitMax);\n\tfloat lobe = max(-(0.25 - 1.0 / 16.0),\n\t\t\tmin(max(lobes.r, max(lobes.g, lobes.b)), 0.0)) * of_Strength;\n\tfloat weight = 1.0 / (4.0 * lobe + 1.0);\n\tofFragData0 = vec4((lobe * (b + d + f + h) + e) * weight, 1.0);\n}\n";
            } else {
               return BLIT_ID.equals(id)
                  ? "#version 460 core\n\nuniform sampler2D InSampler;\n\nin vec2 ofTexCoord;\n\nlayout(location = 0) out vec4 ofFragData0;\n\nvoid main() {\n\tofFragData0 = vec4(texture(InSampler, ofTexCoord).rgb, 1.0);\n}\n"
                  : null;
            }
         } else {
            return VERTEX_ID.equals(id)
               ? "#version 460 core\n\nin vec3 Position;\nin vec2 UV0;\n\nout vec2 ofTexCoord;\n\nvoid main() {\n\tofTexCoord = UV0;\n\tgl_Position = vec4(Position.xy * 2.0 - 1.0, 0.0, 1.0);\n}\n"
               : null;
         }
      }
   );
   private static final RenderScale.Pass EASU = new RenderScale.Pass(UPSCALE_ID);
   private static final RenderScale.Pass RCAS = new RenderScale.Pass(SHARPEN_ID);
   private static final RenderScale.Pass BILINEAR = new RenderScale.Pass(BLIT_ID);
   private static volatile int percent = 100;
   /** The scale the settings chose; {@link #percent} is what is applied, and
    *  the two differ only while dynamic resolution is steering. */
   private static volatile int basePercent = 100;
   private static MappableRingBuffer sharpenBlock;
   private static boolean sharpenBroken;
   private static boolean worldComing;
   private static boolean swapped;
   private static GpuTexture fullColor;
   private static GpuTextureView fullColorView;
   private static GpuTexture fullDepth;
   private static GpuTextureView fullDepthView;
   private static int fullWidth;
   private static int fullHeight;
   private static TextureTarget scaled;
   private static TargetSurface upscaled;
   private static GpuBuffer quad;
   private static final TemporalAccumulation TEMPORAL = new TemporalAccumulation();
   private static boolean outlineScaled;
   /** The upscale path the last scaled frame took, so the log notes it once per change. */
   private static Boolean upscalePathFsr;
   private static volatile boolean refusedAtSize;
   private static int refusedWidth;
   private static int refusedHeight;

   static boolean upscaling() {
      return swapped;
   }

   private RenderScale() {
   }

   public static void wanted(int asked) {
      int clamped = Math.clamp((long)asked, 25, 100);
      basePercent = clamped;
      if (DynamicResolution.enabled()) {
         // The loop reseeds at the new base on the next world frame; until
         // then the applied scale stays where it was, one frame at most.
         DynamicResolution.forget();
      } else {
         applyPercent(clamped);
      }
   }

   private static void applyPercent(int clamped) {
      if (clamped != percent) {
         refusedAtSize = false;
      }

      percent = clamped;
   }

   public static void recover(RenderTarget main) {
      if (swapped && main != null) {
         restore(main);
      }
   }

   public static void frameIntent(boolean rendersWorld) {
      worldComing = rendersWorld;
   }

   public static boolean beginWorld(RenderTarget main) {
      if (main == null) {
         return false;
      } else {
         if (worldComing && DynamicResolution.enabled()) {
            int adjusted = DynamicResolution.adjust(basePercent, System.nanoTime());
            if (adjusted != percent) {
               applyPercent(adjusted);
            }
         }

         int asked = percent;
         if (asked < 100 && worldComing && PackChain.drawingPack() && !BILINEAR.refused) {
            int width = Math.max(1, main.width * asked / 100);
            int height = Math.max(1, main.height * asked / 100);
            if (width >= main.width || height >= main.height) {
               standDown(main);
               return false;
            } else if (!ensure(width, height, main.width, main.height)) {
               standDown(main);
               return false;
            } else {
               resizeOutline(width, height, true);
               RenderTargetAccessor accessor = (RenderTargetAccessor)main;
               fullColor = accessor.velorium$colorTexture();
               fullColorView = accessor.velorium$colorTextureView();
               fullDepth = accessor.velorium$depthTexture();
               fullDepthView = accessor.velorium$depthTextureView();
               fullWidth = main.width;
               fullHeight = main.height;
               RenderTargetAccessor ours = (RenderTargetAccessor)scaled;
               accessor.velorium$colorTexture(ours.velorium$colorTexture());
               accessor.velorium$colorTextureView(ours.velorium$colorTextureView());
               accessor.velorium$depthTexture(ours.velorium$depthTexture());
               accessor.velorium$depthTextureView(ours.velorium$depthTextureView());
               main.width = width;
               main.height = height;
               swapped = true;
               return true;
            }
         } else {
            standDown(main);
            return false;
         }
      }
   }

   public static void endWorld(RenderTarget main, CommandEncoder encoder) {
      if (swapped && main != null) {
         restore(main);
         GpuDevice device = RenderSystem.getDevice();
         GpuTextureView world = ((RenderTargetAccessor)scaled).velorium$colorTextureView();
         boolean fsr = UpscaleSettings.fsrEnabled();
         announceUpscalePath(fsr);
         RenderPipeline easu = fsr ? EASU.get(device) : null;
         RenderPipeline rcas = easu == null || sharpenBroken ? null : RCAS.get(device);
         if (easu != null && rcas != null && upscaled != null) {
            draw(encoder, device, easu, world, upscaled.view(), FilterMode.LINEAR, "Velorium upscale");
            GpuTextureView sharpened = sharpenFrom(encoder, device, main);
            if (!drawSharpen(encoder, device, rcas, sharpened, fullColorView(main))) {
               // The sharpen pass could not be fed its strength this session;
               // the folded upscale still has to reach the window unsharpened.
               RenderPipeline fallback = BILINEAR.get(device);
               if (fallback != null) {
                  draw(encoder, device, fallback, sharpened, fullColorView(main), FilterMode.LINEAR, "Velorium upscale");
               }
            }
         } else if (!fsr && upscaled != null) {
            // FSR is off: the plain path. The scaled world is blitted up to
            // full size, folded there if the fold is wanted, and blitted to
            // the window — EASU and RCAS never run, so the sharpening
            // setting has nothing to sharpen.
            RenderPipeline blit = BILINEAR.get(device);
            if (blit != null) {
               draw(encoder, device, blit, world, upscaled.view(), FilterMode.LINEAR, "Velorium upscale");
               GpuTextureView folded = sharpenFrom(encoder, device, main);
               draw(encoder, device, blit, folded, fullColorView(main), FilterMode.LINEAR, "Velorium upscale");
            } else {
               Velorium.logger()
                  .error(
                     "The {}% render scale is abandoned for this session: no upscale pipeline compiles, so a world rendered small could never reach the window again",
                     percent
                  );
               release();
            }
         } else {
            RenderPipeline fallback = BILINEAR.get(device);
            if (fallback != null) {
               draw(encoder, device, fallback, world, fullColorView(main), FilterMode.LINEAR, "Velorium upscale");
            } else {
               Velorium.logger()
                  .error(
                     "The {}% render scale is abandoned for this session: no upscale pipeline compiles, so a world rendered small could never reach the window again",
                     percent
                  );
               release();
            }
         }
      }
   }

   public static void close() {
      if (swapped) {
         Minecraft minecraft = Minecraft.getInstance();
         RenderTarget main = minecraft != null && minecraft.gameRenderer != null ? minecraft.gameRenderer.mainRenderTarget() : null;
         if (main == null) {
            return;
         }

         restore(main);
      }

      release();
      if (quad != null) {
         quad.close();
         quad = null;
      }

      if (sharpenBlock != null) {
         sharpenBlock.close();
         sharpenBlock = null;
      }
   }

   private static void standDown(RenderTarget main) {
      if (outlineScaled) {
         resizeOutline(main.width, main.height, false);
      }

      release();
   }

   private static void release() {
      if (scaled != null) {
         scaled.destroyBuffers();
         scaled = null;
      }

      if (upscaled != null) {
         upscaled.close();
         upscaled = null;
      }

      TEMPORAL.release();
   }

   private static void restore(RenderTarget main) {
      RenderTargetAccessor accessor = (RenderTargetAccessor)main;
      accessor.velorium$colorTexture(fullColor);
      accessor.velorium$colorTextureView(fullColorView);
      accessor.velorium$depthTexture(fullDepth);
      accessor.velorium$depthTextureView(fullDepthView);
      main.width = fullWidth;
      main.height = fullHeight;
      fullColor = null;
      fullColorView = null;
      fullDepth = null;
      fullDepthView = null;
      swapped = false;
   }

   private static GpuTextureView fullColorView(RenderTarget main) {
      return ((RenderTargetAccessor)main).velorium$colorTextureView();
   }

   /** Notes in the log which upscale path a scaled world is taking, once per change. */
   private static void announceUpscalePath(boolean fsr) {
      if (upscalePathFsr == null || upscalePathFsr != fsr) {
         upscalePathFsr = fsr;
         Velorium.logger().info(fsr ? "Upscale path: FSR 1 (EASU + RCAS)" : "Upscale path: plain bilinear, FSR off");
      }
   }

   private static boolean ensure(int width, int height, int outWidth, int outHeight) {
      if (refusedAtSize && (width != refusedWidth || height != refusedHeight)) {
         refusedAtSize = false;
      }

      if (refusedAtSize) {
         return false;
      } else {
         try {
            if (scaled == null) {
               scaled = GraphicsApi.textureTarget("Velorium scaled world", width, height, true, FORMAT);
               announce(width, height, outWidth, outHeight);
            } else if (scaled.width != width || scaled.height != height) {
               scaled.resize(width, height);
               announce(width, height, outWidth, outHeight);
            }

            if (upscaled == null) {
               upscaled = new TargetSurface("Velorium upscale", FORMAT, false, outWidth, outHeight);
            } else if (upscaled.width() != outWidth || upscaled.height() != outHeight) {
               upscaled.resize(outWidth, outHeight);
            }

            return true;
         } catch (GpuDeviceLossException var5) {
            throw var5;
         } catch (RuntimeException var6) {
            refusedAtSize = true;
            refusedWidth = width;
            refusedHeight = height;
            release();
            Velorium.logger()
               .error(
                  "Velorium could not allocate the scaled world at {}x{}, so the {}% render scale waits for the window to be another size",
                  new Object[]{width, height, percent, var6}
               );
            return false;
         }
      }
   }

   private static void announce(int width, int height, int outWidth, int outHeight) {
      Velorium.logger().info("The world renders at {}x{} for a {}x{} window, render scale {}%", new Object[]{width, height, outWidth, outHeight, percent});
   }

   private static void resizeOutline(int width, int height, boolean scaledNow) {
      Minecraft minecraft = Minecraft.getInstance();
      if (minecraft != null && minecraft.levelRenderer != null) {
         RenderTarget outline = ((LevelRendererOutlineAccessor)minecraft.levelRenderer).velorium$entityOutlineTarget();
         if (outline != null && (outline.width != width || outline.height != height)) {
            outline.resize(width, height);
         }

         outlineScaled = scaledNow;
      }
   }

   private static GpuTextureView sharpenFrom(CommandEncoder encoder, GpuDevice device, RenderTarget main) {
      if (TemporalAccumulation.wanted() && scaled != null) {
         GpuTextureView folded = TEMPORAL.fold(
            encoder,
            device,
            quad(device),
            upscaled.view(),
            PackChain.motionVectors(),
            ((RenderTargetAccessor)scaled).velorium$depthTextureView(),
            main.width,
            main.height,
            scaled.width,
            scaled.height,
            PackPlace.world()
         );
         return folded == null ? upscaled.view() : folded;
      } else {
         TEMPORAL.release();
         return upscaled.view();
      }
   }

   private static void draw(
      CommandEncoder encoder, GpuDevice device, RenderPipeline pipeline, GpuTextureView from, GpuTextureView into, FilterMode filter, String label
   ) {
      RenderPass pass = encoder.createRenderPass(() -> label, into, Optional.empty());

      try {
         GraphicsApi.setPipeline(pass, pipeline);
         RenderSystem.bindDefaultUniforms(pass);
         pass.setVertexBuffer(0, quad(device).slice());
         GraphicsApi.bindTexture(pass, "InSampler", from, RenderSystem.getSamplerCache().getClampToEdge(filter));
         pass.draw(6, 1, 0, 0);
      } catch (Throwable var11) {
         if (pass != null) {
            try {
               pass.close();
            } catch (Throwable var10) {
               var11.addSuppressed(var10);
            }
         }

         throw var11;
      }

      if (pass != null) {
         pass.close();
      }
   }

   /**
    * The RCAS pass, fed the player's sharpening strength through its uniform
    * block. Returns false when the block cannot be written, so the caller can
    * put the unsharpened picture in its place; the failure is latched, since
    * a block that fails once will not heal mid-session.
    */
   private static boolean drawSharpen(CommandEncoder encoder, GpuDevice device, RenderPipeline pipeline, GpuTextureView from, GpuTextureView into) {
      try {
         if (sharpenBlock == null) {
            sharpenBlock = new MappableRingBuffer(() -> "Velorium sharpen", 130, 32);
         }

         sharpenBlock.rotate();
         MappedView mapped = sharpenBlock.currentBuffer().map(false, true);

         try {
            Std140Builder.intoBuffer(mapped.data()).putFloat(sharpenStrength());
         } catch (Throwable var9) {
            if (mapped != null) {
               try {
                  mapped.close();
               } catch (Throwable var8) {
                  var9.addSuppressed(var8);
               }
            }

            throw var9;
         }

         if (mapped != null) {
            mapped.close();
         }

         RenderPass pass = encoder.createRenderPass(() -> "Velorium sharpen", into, Optional.empty());

         try {
            GraphicsApi.setPipeline(pass, pipeline);
            RenderSystem.bindDefaultUniforms(pass);
            pass.setUniform("OfSharpen", sharpenBlock.currentBuffer());
            pass.setVertexBuffer(0, quad(device).slice());
            GraphicsApi.bindTexture(pass, "InSampler", from, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            pass.draw(6, 1, 0, 0);
         } catch (Throwable var10) {
            if (pass != null) {
               try {
                  pass.close();
               } catch (Throwable var11) {
                  var10.addSuppressed(var11);
               }
            }

            throw var10;
         }

         if (pass != null) {
            pass.close();
         }

         return true;
      } catch (GpuDeviceLossException var12) {
         throw var12;
      } catch (RuntimeException var13) {
         sharpenBroken = true;
         Velorium.logger().error("The sharpen pass could not be fed its strength, so upscales run unsharpened for this session", var13);
         return false;
      }
   }

   /**
    * The RCAS lobe multiplier for this frame. The slider's 0–100 maps onto
    * AMD's exponent range 2.0–0.0 (the multiplier is 2^-exponent, so a
    * higher slider means a stronger lobe), with the shipped strength —
    * exponent 0.2 — sitting at 90. Lower render scales sharpen harder on
    * the same setting: the exponent shrinks with the square root of the
    * scale, since a third-size world has further to be rebuilt.
    */
   private static float sharpenStrength() {
      double exponent = 2.0 * (1.0 - UpscaleSettings.sharpness() / 100.0);
      exponent *= Math.sqrt(Math.clamp((long)percent, 25, 100) / 100.0);
      return (float)Math.pow(2.0, -exponent);
   }

   private static RenderPipeline build(Identifier fragment) {
      RenderPipeline.Builder builder = RenderPipeline.builder(new Snippet[0])
         .withLocation(Identifier.fromNamespaceAndPath("velorium", "pipeline/" + fragment.getPath().replace('/', '_')))
         .withVertexShader(VERTEX_ID)
         .withFragmentShader(fragment)
         .withBindGroupLayout(BindGroupLayouts.GLOBALS);
      if (SHARPEN_ID.equals(fragment)) {
         builder.withBindGroupLayout(GraphicsApi.blockAndSamplers("OfSharpen", "InSampler"));
      } else {
         builder.withBindGroupLayout(GraphicsApi.samplers("InSampler"));
      }

      return builder.withVertexBinding(0, DefaultVertexFormat.POSITION_TEX)
         .withColorTargetState(new ColorTargetState(Optional.empty(), FORMAT, 15))
         .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
         .withCull(false)
         .build();
   }

   private static GpuBuffer quad(GpuDevice device) {
      if (quad == null) {
         ByteBuffer vertices = ByteBuffer.allocateDirect(QUAD.length * 4).order(ByteOrder.nativeOrder());
         vertices.asFloatBuffer().put(QUAD);
         quad = device.createBuffer(() -> "Velorium upscale quad", 40, vertices);
      }

      return quad;
   }

   private static final class Pass {
      private final Identifier fragment;
      private RenderPipeline pipeline;
      private boolean refused;

      private Pass(Identifier fragment) {
         this.fragment = fragment;
      }

      private RenderPipeline get(GpuDevice device) {
         if (this.refused) {
            return null;
         } else {
            if (this.pipeline == null) {
               this.pipeline = RenderScale.build(this.fragment);
            }

            try {
               if (GraphicsApi.valid(GraphicsApi.compile(device, this.pipeline, RenderScale.SOURCE))) {
                  return this.pipeline;
               }

               Velorium.logger().error("The {} pass of the render scale did not compile", this.fragment.getPath());
            } catch (GpuDeviceLossException var3) {
               throw var3;
            } catch (RuntimeException var4) {
               Velorium.logger().error("The {} pass of the render scale did not compile", this.fragment.getPath(), var4);
            }

            this.refused = true;
            this.pipeline = null;
            return null;
         }
      }
   }
}
