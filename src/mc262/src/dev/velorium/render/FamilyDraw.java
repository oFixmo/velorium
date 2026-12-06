package dev.velorium.render;

import dev.velorium.pack.source.OpenedPack;
import java.util.Collection;

abstract class FamilyDraw {
   abstract Collection<? extends DumpedProgram> programs();

   abstract void prefetch(OpenedPack var1);

   abstract void rotate();

   abstract void release();
}
