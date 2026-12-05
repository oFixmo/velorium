package dev.velorium.pack.source;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.BooleanSupplier;

public final class ConditionStack {
   private final Deque<ConditionStack.Level> levels = new ArrayDeque<>();

   public void ifDirective(boolean condition) {
      this.push(condition, false);
   }

   public void ifDirective(BooleanSupplier condition) {
      this.push(!this.active() || condition.getAsBoolean(), false);
   }

   public void rewrittenIfDirective(boolean condition) {
      this.push(condition, true);
   }

   private void push(boolean condition, boolean rewritten) {
      boolean parent = this.active();
      this.levels.push(new ConditionStack.Level(parent && condition, condition, parent, rewritten));
   }

   public void rewrittenElifDirective(boolean condition) {
      this.elifDirective(() -> condition);
   }

   public void elifDirective(BooleanSupplier condition) {
      ConditionStack.Level level = this.levels.peek();
      if (level != null) {
         if (level.taken) {
            level.active = false;
         } else {
            boolean value = condition.getAsBoolean();
            level.active = level.parentActive && value;
            level.taken = value;
         }
      }
   }

   public void elseDirective() {
      ConditionStack.Level level = this.levels.peek();
      if (level != null) {
         level.active = level.parentActive && !level.taken;
         level.taken = true;
      }
   }

   public void endifDirective() {
      this.levels.poll();
   }

   public boolean active() {
      ConditionStack.Level level = this.levels.peek();
      return level == null || level.active;
   }

   public int depth() {
      return this.levels.size();
   }

   public int unclosedRewritten() {
      return (int)this.levels.stream().filter(level -> level.rewritten).count();
   }

   private static final class Level {
      private boolean active;
      private boolean taken;
      private final boolean parentActive;
      private final boolean rewritten;

      private Level(boolean active, boolean taken, boolean parentActive, boolean rewritten) {
         this.active = active;
         this.taken = taken;
         this.parentActive = parentActive;
         this.rewritten = rewritten;
      }
   }
}
