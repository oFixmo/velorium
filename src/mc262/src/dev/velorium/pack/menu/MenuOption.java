package dev.velorium.pack.menu;

import dev.velorium.pack.option.PackOption;
import java.util.ArrayList;
import java.util.List;

public record MenuOption(String name, MenuOption.Form form, String defaultValue, List<String> values, boolean slider) {
   private static final List<String> TOGGLE_VALUES = List.of("on", "off");

   public MenuOption(String name, MenuOption.Form form, String defaultValue, List<String> values, boolean slider) {
      values = List.copyOf(values);
      this.name = name;
      this.form = form;
      this.defaultValue = defaultValue;
      this.values = values;
      this.slider = slider;
   }

   public static MenuOption of(PackOption option, boolean slider) {
      if (option.kind() == PackOption.Kind.TOGGLE) {
         return new MenuOption(option.name(), MenuOption.Form.TOGGLE, option.defaultOff() ? "off" : "on", TOGGLE_VALUES, false);
      } else if (option.kind() == PackOption.Kind.CONST && "bool".equals(option.constType())) {
         return new MenuOption(option.name(), MenuOption.Form.TOGGLE, "true".equals(option.defaultText()) ? "on" : "off", TOGGLE_VALUES, false);
      } else {
         List<String> values = new ArrayList<>(option.values());
         if (!values.isEmpty() && !values.contains(option.defaultText())) {
            values.add(option.defaultText());
         }

         MenuOption.Form form = values.size() < 2 ? MenuOption.Form.FIXED : MenuOption.Form.CYCLE;
         return new MenuOption(option.name(), form, option.defaultText(), values, slider && form == MenuOption.Form.CYCLE);
      }
   }

   public int indexOf(String value) {
      int found = this.values.indexOf(value);
      return found >= 0 ? found : Math.max(0, this.values.indexOf(this.defaultValue));
   }

   public String at(int index) {
      return this.values.isEmpty() ? this.defaultValue : this.values.get(Math.floorMod(index, this.values.size()));
   }

   public int size() {
      return this.values.size();
   }

   public static enum Form {
      TOGGLE,
      CYCLE,
      FIXED;
   }
}
