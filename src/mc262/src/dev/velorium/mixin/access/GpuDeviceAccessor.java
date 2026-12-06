package dev.velorium.mixin.access;

import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.systems.GpuDeviceBackend;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

// 26.2 form: there is no frontend device wrapper; the systems device holds
// its backend directly.
@Mixin({GpuDevice.class})
public interface GpuDeviceAccessor {
   @Accessor("backend")
   GpuDeviceBackend velorium$backend();
}
