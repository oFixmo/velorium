package dev.velorium.screen;

import dev.velorium.pack.menu.MenuValues;
import dev.velorium.pack.source.PackLang;
import java.nio.file.Path;
import net.minecraft.network.chat.Component;

public interface ScreenHost {
   MenuValues values();

   PackLang lang();

   void refresh();

   void openPage(String var1);

   void back();

   boolean showingComment();

   void hovered(PageWidget var1, boolean var2);

   void onTop(Runnable var1);

   void announce(Component var1);

   Path settingsFile();

   void resetSettings();

   void importSettings(Path var1);
}
