package dev.velorium.pack.menu;

public sealed interface MenuSlot permits MenuSlot.Blank, MenuSlot.Option, MenuSlot.Link, MenuSlot.Profiles {
   public record Blank() implements MenuSlot {
   }

   public record Link(String page, boolean resolved) implements MenuSlot {
   }

   public record Option(MenuOption option) implements MenuSlot {
   }

   public record Profiles() implements MenuSlot {
   }
}
