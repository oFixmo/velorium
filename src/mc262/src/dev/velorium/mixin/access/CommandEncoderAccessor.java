package dev.velorium.mixin.access;

import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.CommandEncoderBackend;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

// 26.2 form: the systems encoder holds its backend behind a protected
// method of its own; no frontend wrapper exists.
@Mixin({CommandEncoder.class})
public interface CommandEncoderAccessor {
   @Invoker("backend")
   CommandEncoderBackend velorium$backend();
}
