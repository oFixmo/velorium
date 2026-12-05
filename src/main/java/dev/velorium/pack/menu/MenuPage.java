package dev.velorium.pack.menu;

import java.util.List;

public record MenuPage(String name, List<MenuSlot> slots, int columns) {
   public MenuPage(String name, List<MenuSlot> slots, int columns) {
      slots = List.copyOf(slots);
      this.name = name;
      this.slots = slots;
      this.columns = columns;
   }
}
