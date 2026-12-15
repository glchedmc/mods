package dev.glchd.baselight.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

public abstract class ThemedScreen extends Screen {
   
   protected final Screen parent;
   private final String titleText;
   protected int px;
   protected int py;
   protected int pw;
   protected int ph;
   protected int lx;
   protected int ly;
   protected int lw;
   protected int lh;
   protected int rx;
   protected int ry;
   protected int rw;
   protected int rh;
   protected int mouseX;
   protected int mouseY;
   private int scroll;
   private int content;
   private final List<ThemedScreen.Hit> hits = new ArrayList<>();
   private final List<ThemedScreen.Hit> popupHits = new ArrayList<>();
   private int clipX0;
   private int clipY0;
   private int clipX1;
   private int clipY1;
   
   private ThemedScreen.Hit dragging;
   private boolean inPopupDraw;
   private final List<ThemedScreen.Section> sections = new ArrayList<>();
   private final List<EditBox> fields = new ArrayList<>();
   
   private ThemedScreen.ColorTarget popup;
   private final int[] popupRect = new int[4];
   
   private BooleanSupplier masterGet;
   
   private Consumer<Boolean> masterSet;
   
   private String masterTip;
   private static final int[] PALETTE = new int[]{
      16732754,
      16747088,
      16766784,
      13041408,
      6942894,
      1960374,
      5227511,
      5213439,
      8146431,
      14696699,
      16728193,
      16777215,
      12000284,
      15094016,
      16361509,
      8172354,
      41298,
      44225,
      161725,
      3162015,
      6953882,
      8916559,
      10395294,
      4342338
   };

   protected ThemedScreen(String title, Screen parent) {
      super(Component.literal(title));
      this.titleText = title;
      this.parent = parent;
   }

   protected abstract void build();

   protected abstract void save();

   protected String subtitle() {
      return "";
   }

   protected String footerLeft() {
      return "Esc close";
   }

   protected String footerRight() {
      return "";
   }

   protected int rightPaneWidth(int panelWidth) {
      return 0;
   }

   protected void initRightPane() {
   }

   protected void drawRightPane(GuiGraphicsExtractor g) {
   }

   protected boolean scrollRightPane(double x, double y, double amount) {
      return false;
   }

   protected boolean isOpenKey(KeyEvent event) {
      return false;
   }

   protected int preferredWidth() {
      return 500;
   }

   protected int preferredHeight() {
      return 312;
   }

   protected boolean extraKey(KeyEvent event) {
      return false;
   }

   protected void master(BooleanSupplier get, Consumer<Boolean> set, String tip) {
      this.masterGet = get;
      this.masterSet = set;
      this.masterTip = tip;
   }

   protected ThemedScreen.Section section(String title) {
      ThemedScreen.Section s = new ThemedScreen.Section(title);
      this.sections.add(s);
      return s;
   }

   protected void row(ThemedScreen.Section s, int h, ThemedScreen.RowDraw d) {
      s.rows.add(new ThemedScreen.Row(h, d));
   }

   protected void toggle(ThemedScreen.Section s, String label, BooleanSupplier get, Consumer<Boolean> set, String tip) {
      this.row(s, 17, (g, x, y, w) -> {
         boolean on = get.getAsBoolean();
         g.text(this.font, this.clip(label, w - 46), x + 8, y + 5, on ? -1513232 : -5197628, false);
         this.drawSwitch(g, x + w - 8 - 22, y + 3, on);
         ThemedScreen.Hit h = this.hit(x + 2, y, w - 4, 17);
         if (h != null) {
            h.left = () -> {
               set.accept(!get.getAsBoolean());
               this.save();
            };
            h.tip = tip == null ? null : List.of(tip);
            if (h.contains(this.mouseX, this.mouseY)) {
               Ui.rr(g, x + 2, y, w - 4, 17, 3, 352321535);
            }
         }
      });
   }

   protected void slider(
      ThemedScreen.Section s, String label, double min, double max, double step, DoubleSupplier get, DoubleConsumer set, String unit, String tip
   ) {
      this.row(s, 26, (g, x, y, w) -> {
         double v = get.getAsDouble();
         String val = fmt(v) + unit;
         g.text(this.font, this.clip(label, w - 20 - this.font.width(val)), x + 8, y + 3, -1513232, false);
         g.text(this.font, val, x + w - 8 - this.font.width(val), y + 3, -7500381, false);
         int tx = x + 8;
         int tw = w - 16;
         int ty = y + 17;
         float frac = (float)Math.max(0.0, Math.min(1.0, (v - min) / (max - min)));
         Ui.rr(g, tx, ty, tw, 4, 2, -13882309);
         Ui.rr(g, tx, ty, Math.max(4, (int)(tw * frac)), 4, 2, -11563777);
         int kx = tx + (int)((tw - 8) * frac);
         Ui.rr(g, kx, ty - 2, 8, 8, 4, -1);
         ThemedScreen.Hit h = this.hit(tx - 2, y + 12, tw + 4, 13);
         if (h != null) {
            h.trackX = tx + 4;
            h.trackW = tw - 8;
            h.drag = fr -> {
               double nv = min + Math.max(0.0, Math.min(1.0, fr)) * (max - min);
               nv = Math.round(nv / step) * step;
               set.accept(Math.max(min, Math.min(max, nv)));
            };
            h.tip = tip == null ? null : List.of(tip);
            h.left = () -> {};
         }
      });
   }

   protected void segmented(ThemedScreen.Section s, String label, String[] labels, IntSupplier get, IntConsumer set, String tip) {
      this.row(s, 30, (g, x, y, w) -> {
         g.text(this.font, this.clip(label, w - 16), x + 8, y + 3, -1513232, false);
         int n = labels.length;
         int bx = x + 8;
         int bw = w - 16;
         int by = y + 14;
         int sw = bw / n;
         int cur = get.getAsInt();
         Ui.rr(g, bx, by, sw * n, 14, 4, -13882309);

         for (int i = 0; i < n; i++) {
            boolean sel = i == cur;
            int sx = bx + i * sw;
            if (sel) {
               Ui.rr(g, sx + 1, by + 1, sw - 2, 12, 3, -11563777);
            }

            String t = this.clip(labels[i], sw - 4);
            g.text(this.font, t, sx + (sw - this.font.width(t)) / 2, by + 3, sel ? -1 : -7500381, false);
            int idx = i;
            ThemedScreen.Hit h = this.hit(sx, by, sw, 14);
            if (h != null) {
               h.left = () -> {
                  set.accept(idx);
                  this.save();
               };
               h.tip = tip == null ? null : List.of(tip);
               if (!sel && h.contains(this.mouseX, this.mouseY)) {
                  Ui.rr(g, sx + 1, by + 1, sw - 2, 12, 3, 352321535);
               }
            }
         }
      });
   }

   protected <E extends Enum<E>> void segmented(ThemedScreen.Section s, String label, E[] values, Supplier<E> get, Consumer<E> set, String tip) {
      String[] labels = new String[values.length];

      for (int i = 0; i < values.length; i++) {
         labels[i] = pretty(values[i]);
      }

      this.segmented(s, label, labels, () -> get.get().ordinal(), ix -> set.accept(values[ix]), tip);
   }

   protected void color(ThemedScreen.Section s, String label, IntSupplier get, IntConsumer set, int def, String tip) {
      this.row(s, 19, (g, x, y, w) -> {
         int col = 0xFF000000 | get.getAsInt();
         g.text(this.font, this.clip(label, w - 40), x + 8, y + 6, -1513232, false);
         Ui.rrb(g, x + w - 8 - 22, y + 3, 22, 13, 4, col, Ui.mix(col, -16777216, 0.45F));
         ThemedScreen.Hit h = this.hit(x + 2, y, w - 4, 19);
         if (h != null) {
            h.left = () -> this.openColor(label, get, set, () -> set.accept(def & 16777215));
            h.tip = List.of(tip != null ? tip : "Click to change the color");
            if (h.contains(this.mouseX, this.mouseY)) {
               Ui.rr(g, x + 2, y, w - 4, 19, 3, 352321535);
            }
         }
      });
   }

   protected void toggleColor(
      ThemedScreen.Section s, String label, BooleanSupplier get, Consumer<Boolean> set, IntSupplier colGet, IntConsumer colSet, int def, String tip
   ) {
      this.row(s, 19, (g, x, y, w) -> {
         boolean on = get.getAsBoolean();
         int col = 0xFF000000 | colGet.getAsInt();
         Ui.rrb(g, x + 8, y + 3, 14, 13, 4, col, Ui.mix(col, -16777216, 0.45F));
         ThemedScreen.Hit sw = this.hit(x + 6, y + 1, 18, 17);
         if (sw != null) {
            sw.left = () -> this.openColor(label + " color", colGet, colSet, () -> colSet.accept(def & 16777215));
            sw.tip = List.of("Change the " + label.toLowerCase(Locale.ROOT) + " color");
         }

         g.text(this.font, this.clip(label, w - 66), x + 28, y + 6, on ? -1513232 : -5197628, false);
         this.drawSwitch(g, x + w - 8 - 22, y + 4, on);
         ThemedScreen.Hit h = this.hit(x + 26, y, w - 28, 19);
         if (h != null) {
            h.left = () -> {
               set.accept(!get.getAsBoolean());
               this.save();
            };
            h.tip = tip == null ? null : List.of(tip);
            if (h.contains(this.mouseX, this.mouseY)) {
               Ui.rr(g, x + 26, y, w - 28, 19, 3, 352321535);
            }
         }
      });
   }

   protected void buttons(ThemedScreen.Section s, String[] labels, Runnable[] actions, String[] tips) {
      this.row(s, 19, (g, x, y, w) -> {
         int n = labels.length;
         int bw = (w - 16 - (n - 1) * 3) / n;

         for (int i = 0; i < n; i++) {
            int bx = x + 8 + i * (bw + 3);
            Runnable act = actions[i];
            this.chip(g, bx, y + 2, bw, 14, labels[i], false, () -> {
               act.run();
               this.save();
            }, tips == null ? null : tips[i]);
         }
      });
   }

   protected void info(ThemedScreen.Section s, String label, Supplier<String> value) {
      this.row(s, 14, (g, x, y, w) -> {
         String v = value.get();
         g.text(this.font, this.clip(label, w - 20 - this.font.width(v)), x + 8, y + 3, -5197628, false);
         g.text(this.font, v, x + w - 8 - this.font.width(v), y + 3, -7500381, false);
      });
   }

   protected void keyInfo(ThemedScreen.Section s, String label, KeyMapping key) {
      this.row(s, 15, (g, x, y, w) -> {
         String v = key.getTranslatedKeyMessage().getString();
         g.text(this.font, this.clip(label, w - 30 - this.font.width(v)), x + 8, y + 4, -5197628, false);
         int kw = this.font.width(v) + 8;
         Ui.rrb(g, x + w - 8 - kw, y + 1, kw, 13, 3, -14803414, -14277069);
         g.text(this.font, v, x + w - 4 - kw, y + 3, -1513232, false);
         ThemedScreen.Hit h = this.hit(x + 2, y, w - 4, 15);
         if (h != null) {
            h.tip = List.of("Rebind in Options > Controls > Key Binds");
         }
      });
   }

   protected void note(ThemedScreen.Section s, String text) {
      this.row(s, 4 + 10 * Math.max(1, this.estimateLines(text)), (g, x, y, w) -> {
         List<String> ls = this.wrap(text, w - 16);

         for (int i = 0; i < ls.size(); i++) {
            g.text(this.font, ls.get(i), x + 8, y + 2 + i * 10, -9671548, false);
         }
      });
   }

   private int estimateLines(String text) {
      return this.wrap(text, 150).size();
   }

   protected void textField(ThemedScreen.Section s, String label, Supplier<String> get, Consumer<String> set, String hint, int maxLen, String tip) {
      EditBox box = new EditBox(this.font, 0, 0, 100, 10, Component.literal(label));
      box.setBordered(false);
      box.setMaxLength(maxLen);
      box.setHint(Component.literal(hint).withStyle(ChatFormatting.DARK_GRAY));
      box.setValue(get.get());
      box.setResponder(v -> {
         set.accept(v);
         this.save();
      });
      box.setVisible(false);
      this.addRenderableWidget(box);
      this.fields.add(box);
      this.row(s, 32, (g, x, y, w) -> {
         g.text(this.font, this.clip(label, w - 16), x + 8, y + 3, -1513232, false);
         int fx = x + 8;
         int fy = y + 14;
         int fw = w - 16;
         Ui.rrb(g, fx, fy, fw, 16, 5, -15461348, box.isFocused() ? -11563777 : -14277069);
         box.setX(fx + 5);
         box.setY(fy + 4);
         box.setWidth(fw - 10 - (box.getValue().isEmpty() ? 0 : 10));
         boolean inView = fy >= this.clipY0 && fy + 16 <= this.clipY1;
         box.setVisible(inView);
         ThemedScreen.Hit h = this.hit(fx, fy, fw, 16);
         if (h != null) {
            h.left = () -> {
               this.setFocused(box);
               box.setFocused(true);
            };
            h.tip = tip == null ? null : List.of(tip);
         }

         if (!box.getValue().isEmpty()) {
            g.text(this.font, "×", fx + fw - 10, fy + 4, -7500381, false);
            ThemedScreen.Hit c = this.hit(fx + fw - 12, fy, 12, 16);
            if (c != null) {
               c.left = () -> box.setValue("");
            }
         }
      });
   }

   protected void drawSwitch(GuiGraphicsExtractor g, int x, int y, boolean on) {
      Ui.rr(g, x, y, 22, 11, 5, on ? -11563777 : -13092791);
      Ui.rr(g, on ? x + 12 : x + 2, y + 2, 7, 7, 3, -1);
   }

   
   protected ThemedScreen.Hit chip(
      GuiGraphicsExtractor g, int x, int y, int w, int h, String label, boolean selected, Runnable onClick, String tip
   ) {
      ThemedScreen.Hit hh = this.hit(x, y, w, h);
      boolean hov = hh != null && hh.contains(this.mouseX, this.mouseY);
      int fill = selected ? -11563777 : (hov ? -13948101 : -14803414);
      int border = selected ? -8410369 : (hov ? -11908510 : -14277069);
      Ui.rrb(g, x, y, w, h, 4, fill, border);
      String t = this.clip(label, w - 4);
      g.text(this.font, t, x + (w - this.font.width(t)) / 2, y + (h - 8) / 2, !selected && !hov ? -1513232 : -1, false);
      if (hh != null) {
         hh.left = onClick;
         hh.tip = tip == null ? null : List.of(tip);
      }

      return hh;
   }

   protected void scrollbar(GuiGraphicsExtractor g, int x, int y, int h, int total, int scr) {
      if (total > h) {
         Ui.rr(g, x, y, 3, h, 1, -14869208);
         int bh = Math.max(14, h * h / total);
         int by = y + (int)((long)(h - bh) * scr / (total - h));
         Ui.rr(g, x, by, 3, bh, 1, -10855822);
      }
   }

   
   protected ThemedScreen.Hit hit(int x, int y, int w, int h) {
      int x0 = Math.max(x, this.clipX0);
      int y0 = Math.max(y, this.clipY0);
      int x1 = Math.min(x + w, this.clipX1);
      int y1 = Math.min(y + h, this.clipY1);
      if (x1 > x0 && y1 > y0) {
         ThemedScreen.Hit hh = new ThemedScreen.Hit();
         hh.x = x0;
         hh.y = y0;
         hh.w = x1 - x0;
         hh.h = y1 - y0;
         (this.popup != null && this.inPopupDraw ? this.popupHits : this.hits).add(hh);
         return hh;
      } else {
         return null;
      }
   }

   protected void setClip(int x0, int y0, int x1, int y1) {
      this.clipX0 = x0;
      this.clipY0 = y0;
      this.clipX1 = x1;
      this.clipY1 = y1;
   }

   protected void openColor(String title, IntSupplier get, IntConsumer set, Runnable reset) {
      this.popup = new ThemedScreen.ColorTarget(title, get, set, reset);
   }

   protected String clip(String s, int maxW) {
      if (this.font.width(s) <= maxW) {
         return s;
      } else {
         String e = "…";
         int n = s.length();

         while (n > 0 && this.font.width(s.substring(0, n) + e) > maxW) {
            n--;
         }

         return s.substring(0, n) + e;
      }
   }

   protected List<String> wrap(String text, int maxW) {
      List<String> out = new ArrayList<>();
      StringBuilder line = new StringBuilder();

      for (String word : text.split(" ")) {
         String test = line.isEmpty() ? word : line + " " + word;
         if (this.font.width(test) > maxW && !line.isEmpty()) {
            out.add(line.toString());
            line = new StringBuilder(word);
         } else {
            line = new StringBuilder(test);
         }
      }

      if (!line.isEmpty()) {
         out.add(line.toString());
      }

      return out;
   }

   public static String fmt(double d) {
      return d == Math.rint(d) ? Long.toString((long)d) : String.format(Locale.ROOT, "%.1f", d);
   }

   public static String pretty(Object v) {
      String s = String.valueOf(v).replace('_', ' ').toLowerCase(Locale.ROOT);
      return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
   }

   @Override
   protected void init() {
      this.sections.clear();
      this.fields.clear();
      this.pw = Math.min(this.width - 10, this.preferredWidth());
      this.ph = Math.min(this.height - 10, this.preferredHeight());
      this.px = (this.width - this.pw) / 2;
      this.py = (this.height - this.ph) / 2;
      int right = this.rightPaneWidth(this.pw);
      this.ly = this.py + 28;
      this.lh = this.ph - 28 - 18;
      this.lx = this.px + 8;
      if (right > 0) {
         this.lw = this.pw - 16 - 8 - right;
         this.rx = this.lx + this.lw + 8;
         this.rw = this.px + this.pw - 8 - this.rx;
      } else {
         this.lw = this.pw - 16;
         this.rx = this.px + this.pw - 8;
         this.rw = 0;
      }

      this.ry = this.ly;
      this.rh = this.lh;
      this.build();
      this.initRightPane();
   }

   @Override
   public boolean isPauseScreen() {
      return false;
   }

   @Override
   public void removed() {
      this.save();
   }

   @Override
   public void onClose() {
      Minecraft.getInstance().gui.setScreen(this.parent);
   }

   @Override
   public void extractBackground(GuiGraphicsExtractor g) { int mx = g.mouseX(); int my = g.mouseY(); float a = g.partialTicks();
      this.mouseX = mx;
      this.mouseY = my;
      this.hits.clear();
      this.popupHits.clear();
      this.inPopupDraw = false;
      g.fill(0, 0, this.width, this.height, -1728053248);
      Ui.rrb(g, this.px - 1, this.py - 1, this.pw + 2, this.ph + 2, 6, -233828330, -13750722);
      this.setClip(0, 0, this.width, this.height);
      this.drawHeader(g);
      this.drawCards(g);
      if (this.rw > 0) {
         this.setClip(this.rx, this.ry, this.rx + this.rw, this.ry + this.rh);
         this.drawRightPane(g);
         this.setClip(0, 0, this.width, this.height);
      }

      this.drawFooter(g);
   }

   @Override
   public void extractRenderState(GuiGraphicsExtractor g) { int mx = g.mouseX(); int my = g.mouseY(); float a = g.partialTicks();
      super.extractRenderState(g);
      this.setClip(0, 0, this.width, this.height);
      if (this.popup != null) {
         this.drawPopup(g);
      }

      this.drawTooltip(g);
   }

   private void drawHeader(GuiGraphicsExtractor g) {
      Ui.rr(g, this.px + 8, this.py + 8, 3, 12, 1, -11563777);
      Component t = Component.literal(this.titleText).withStyle(ChatFormatting.BOLD);
      g.text(this.font, t, this.px + 16, this.py + 10, -1513232, false);
      int cx = this.px + this.pw - 22;
      int subX = this.px + 16 + this.font.width(t) + 8;
      int subMax = cx - subX - (this.masterGet != null ? 70 : 8);
      String sub = this.subtitle();
      if (!sub.isEmpty() && subMax > 20) {
         g.text(this.font, this.clip(sub, subMax), subX, this.py + 10, -7500381, false);
      }

      boolean closeHover = this.mouseX >= cx && this.mouseX < cx + 14 && this.mouseY >= this.py + 6 && this.mouseY < this.py + 20;
      Ui.rr(g, cx, this.py + 6, 14, 14, 4, closeHover ? -10867403 : -14474449);
      g.text(this.font, "×", cx + 4, this.py + 9, closeHover ? -32640 : -7500381, false);
      ThemedScreen.Hit ch = this.hit(cx, this.py + 6, 14, 14);
      if (ch != null) {
         ch.left = this::onClose;
      }

      if (this.masterGet != null && this.masterSet != null) {
         boolean on = this.masterGet.getAsBoolean();
         String lab = on ? "ON" : "OFF";
         int sx = cx - 8 - 22;
         this.drawSwitch(g, sx, this.py + 8, on);
         g.text(this.font, lab, sx - 6 - this.font.width(lab), this.py + 10, on ? -8528742 : -7500381, false);
         ThemedScreen.Hit mh = this.hit(sx - 6 - this.font.width(lab) - 4, this.py + 4, this.font.width(lab) + 38, 18);
         if (mh != null) {
            Consumer<Boolean> set = this.masterSet;
            BooleanSupplier get = this.masterGet;
            mh.left = () -> {
               set.accept(!get.getAsBoolean());
               this.save();
            };
            mh.tip = this.masterTip == null ? null : List.of(this.masterTip);
         }
      }

      g.fill(this.px + 8, this.py + 25, this.px + this.pw - 8, this.py + 26, -14474449);
   }

   private void drawCards(GuiGraphicsExtractor g) {
      boolean twoCols = this.rw == 0 && this.lw >= 300 && this.sections.size() > 1;
      int cols = twoCols ? 2 : 1;
      int[] colH = new int[cols];
      int[] place = new int[this.sections.size()];
      int[] placeY = new int[this.sections.size()];

      for (int i = 0; i < this.sections.size(); i++) {
         int c = 0;

         for (int k = 1; k < cols; k++) {
            if (colH[k] < colH[c]) {
               c = k;
            }
         }

         place[i] = c;
         placeY[i] = colH[c];
         colH[c] += this.sections.get(i).height() + 5;
      }

      int total = 0;

      for (int h : colH) {
         total = Math.max(total, h);
      }

      this.content = total;
      this.scroll = Math.max(0, Math.min(this.scroll, Math.max(0, total - this.lh)));
      int avail = this.lw - (total > this.lh ? 6 : 0);
      int cw = cols == 2 ? (avail - 6) / 2 : avail;

      for (EditBox b : this.fields) {
         b.setVisible(false);
      }

      g.enableScissor(this.lx, this.ly, this.lx + this.lw, this.ly + this.lh);
      this.setClip(this.lx, this.ly, this.lx + this.lw, this.ly + this.lh);

      for (int i = 0; i < this.sections.size(); i++) {
         ThemedScreen.Section s = this.sections.get(i);
         int x = this.lx + place[i] * (cw + 6);
         int y = this.ly - this.scroll + placeY[i];
         int h = s.height();
         boolean visible = y + h > this.ly - 2 && y < this.ly + this.lh + 2;
         if (visible) {
            Ui.rrb(g, x, y, cw, h, 5, -15198175, -14277069);
            g.text(this.font, s.title, x + 8, y + 6, -11563777, false);
         }

         int ry2 = y + 20;

         for (ThemedScreen.Row r : s.rows) {
            if (visible && ry2 + r.h > this.ly - 2 && ry2 < this.ly + this.lh + 2) {
               r.draw.draw(g, x, ry2, cw);
            }

            ry2 += r.h;
         }
      }

      g.disableScissor();
      this.scrollbar(g, this.lx + this.lw - 3, this.ly, this.lh, total, this.scroll);
      this.setClip(0, 0, this.width, this.height);
   }

   private void drawFooter(GuiGraphicsExtractor g) {
      int fy = this.py + this.ph - 14;
      g.fill(this.px + 8, fy - 3, this.px + this.pw - 8, fy - 2, -14474449);
      String r = this.footerRight();
      int rwid = this.font.width(r);
      g.text(this.font, this.clip(this.footerLeft(), this.pw - 30 - rwid), this.px + 10, fy + 2, -9671548, false);
      g.text(this.font, r, this.px + this.pw - 10 - rwid, fy + 2, -7500381, false);
   }

   private void drawPopup(GuiGraphicsExtractor g) {
      ThemedScreen.ColorTarget t = this.popup;
      this.inPopupDraw = true;
      g.nextStratum();
      g.fill(0, 0, this.width, this.height, -1728053248);
      this.hits.clear();
      this.setClip(0, 0, this.width, this.height);
      int w = 170;
      int h = 98;
      int x = (this.width - w) / 2;
      int y = (this.height - h) / 2;
      Ui.rrb(g, x, y, w, h, 6, -15461348, -12961200);
      g.text(this.font, this.clip(t.title, w - 50), x + 8, y + 7, -1513232, false);
      int cur = t.get.getAsInt() & 16777215;
      Ui.rrb(g, x + w - 8 - 24, y + 5, 24, 12, 4, 0xFF000000 | cur, -12961200);

      for (int i = 0; i < PALETTE.length; i++) {
         int sx = x + 7 + i % 12 * 13;
         int sy = y + 22 + i / 12 * 13;
         int c = PALETTE[i];
         Ui.rrb(g, sx, sy, 11, 11, 3, 0xFF000000 | c, c == cur ? -1 : Ui.mix(0xFF000000 | c, -16777216, 0.5F));
         ThemedScreen.Hit hh = this.hit(sx, sy, 11, 11);
         if (hh != null) {
            hh.left = () -> {
               t.set.accept(c);
               this.save();
            };
         }
      }

      int hx = x + 7;
      int hy = y + 52;
      int hw = w - 14;

      for (int ix = 0; ix < hw; ix++) {
         g.fill(hx + ix, hy, hx + ix + 1, hy + 10, 0xFF000000 | Ui.hsv((float)ix / hw, 0.85F, 1.0F));
      }

      ThemedScreen.Hit hue = this.hit(hx, hy - 2, hw, 14);
      if (hue != null) {
         hue.trackX = hx;
         hue.trackW = hw;
         hue.drag = fr -> {
            t.set.accept(Ui.hsv((float)Math.max(0.0, Math.min(0.999, fr)), 0.85F, 1.0F));
            this.save();
         };
         hue.left = () -> {};
      }

      g.text(this.font, "Hue", hx, hy + 13, -7500381, false);
      int by = y + h - 18;
      if (t.reset != null) {
         Ui.rrb(g, x + 7, by, 70, 13, 4, -14803414, -14277069);
         g.text(this.font, "Reset", x + 7 + (70 - this.font.width("Reset")) / 2, by + 3, -1513232, false);
         ThemedScreen.Hit rh = this.hit(x + 7, by, 70, 13);
         if (rh != null) {
            rh.left = () -> {
               t.reset.run();
               this.save();
            };
         }
      }

      Ui.rrb(g, x + w - 7 - 70, by, 70, 13, 4, -11563777, -8410369);
      g.text(this.font, "Done", x + w - 7 - 70 + (70 - this.font.width("Done")) / 2, by + 3, -1, false);
      ThemedScreen.Hit dh = this.hit(x + w - 77, by, 70, 13);
      if (dh != null) {
         dh.left = () -> this.popup = null;
      }

      this.inPopupDraw = false;
      this.popupRect[0] = x;
      this.popupRect[1] = y;
      this.popupRect[2] = w;
      this.popupRect[3] = h;
   }

   private void drawTooltip(GuiGraphicsExtractor g) {
      if (this.dragging == null) {
         List<ThemedScreen.Hit> src = this.popup != null ? this.popupHits : this.hits;
         ThemedScreen.Hit over = find(src, this.mouseX, this.mouseY);
         if (over != null && over.tip != null && !over.tip.isEmpty()) {
            int w = 0;

            for (String s : over.tip) {
               w = Math.max(w, this.font.width(s));
            }

            int h = over.tip.size() * 10 + 6;
            int x = Math.max(2, Math.min(this.mouseX + 10, this.width - w - 10));
            int y = Math.min(this.mouseY + 10, this.height - h - 4);
            g.nextStratum();
            Ui.rrb(g, x, y, w + 8, h, 4, -267382760, -12961200);

            for (int i = 0; i < over.tip.size(); i++) {
               g.text(this.font, over.tip.get(i), x + 4, y + 4 + i * 10, i == 0 ? -1 : -7500381, false);
            }
         }
      }
   }

   
   private static ThemedScreen.Hit find(List<ThemedScreen.Hit> list, double mx, double my) {
      for (int i = list.size() - 1; i >= 0; i--) {
         if (list.get(i).contains(mx, my)) {
            return list.get(i);
         }
      }

      return null;
   }

   
   private EditBox fieldAt(double mx, double my) {
      for (GuiEventListener l : this.children()) {
         if (l instanceof EditBox b && b.isVisible() && mx >= b.getX() - 6 && mx < b.getX() + b.getWidth() + 4 && my >= b.getY() - 4 && my < b.getY() + 12) {
            return b;
         }
      }

      return null;
   }

   @Override
   public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
      double mx = event.x();
      double my = event.y();
      if (this.popup != null) {
         ThemedScreen.Hit h = find(this.popupHits, mx, my);
         if (h != null && event.button() == 1) {
            if (h.left != null) {
               h.left.run();
            }

            if (h.drag != null) {
               this.dragging = h;
               h.drag.accept((mx - h.trackX) / Math.max(1, h.trackW));
            }
         } else if (h == null
            && (mx < this.popupRect[0] || mx > this.popupRect[0] + this.popupRect[2] || my < this.popupRect[1] || my > this.popupRect[1] + this.popupRect[3])) {
            this.popup = null;
         }

         return true;
      } else {
         EditBox field = this.fieldAt(mx, my);
         if (this.getFocused() instanceof EditBox focused && focused != field) {
            focused.setFocused(false);
            this.setFocused(null);
         }

         if (field != null) {
            this.setFocused(field);
            field.setFocused(true);
            super.mouseClicked(event, doubleClick);
            ThemedScreen.Hit clear = find(this.hits, mx, my);
            if (clear != null && mx > field.getX() + field.getWidth() + 2 && clear.left != null && event.button() == 1) {
               clear.left.run();
            }

            return true;
         } else {
            ThemedScreen.Hit h = find(this.hits, mx, my);
            if (h != null) {
               if (event.button() == 1 && h.left != null) {
                  h.left.run();
               }

               if (event.button() == 3 && h.right != null) {
                  h.right.run();
               }

               if (event.button() == 1 && h.drag != null) {
                  this.dragging = h;
                  h.drag.accept((mx - h.trackX) / Math.max(1, h.trackW));
               }

               return true;
            } else {
               return mx >= this.px && mx < this.px + this.pw && my >= this.py && my < this.py + this.ph || super.mouseClicked(event, doubleClick);
            }
         }
      }
   }

   @Override
   public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
      if (this.dragging != null && this.dragging.drag != null) {
         this.dragging.drag.accept((event.x() - this.dragging.trackX) / Math.max(1, this.dragging.trackW));
         return true;
      } else {
         return super.mouseDragged(event, dx, dy);
      }
   }

   @Override
   public boolean mouseReleased(MouseButtonEvent event) {
      if (this.dragging != null) {
         this.dragging = null;
         this.save();
         return true;
      } else {
         return super.mouseReleased(event);
      }
   }

   @Override
   public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
      if (this.popup != null) {
         return true;
      } else if (this.rw > 0 && x >= this.rx && x < this.rx + this.rw && y >= this.ry && y < this.ry + this.rh && this.scrollRightPane(x, y, scrollY)) {
         return true;
      } else {
         int step = (int)Math.round(-scrollY * 20.0);
         this.scroll = Math.max(0, Math.min(Math.max(0, this.content - this.lh), this.scroll + step));
         return true;
      }
   }

   @Override
   public boolean keyPressed(KeyEvent event) {
      boolean typing = this.getFocused() instanceof EditBox b && b.isFocused();
      if (event.key() == 41) {
         if (this.popup != null) {
            this.popup = null;
            return true;
         } else if (typing) {
            this.getFocused().setFocused(false);
            this.setFocused(null);
            return true;
         } else {
            this.onClose();
            return true;
         }
      } else {
         if (!typing) {
            if (this.isOpenKey(event)) {
               this.popup = null;
               this.onClose();
               return true;
            }

            if (this.extraKey(event)) {
               return true;
            }
         }

         return super.keyPressed(event);
      }
   }

   private record ColorTarget(String title, IntSupplier get, IntConsumer set, Runnable reset) {
   }

   public static final class Hit {
      public int x;
      public int y;
      public int w;
      public int h;
      
      public Runnable left;
      
      public Runnable right;
      
      public DoubleConsumer drag;
      
      public List<String> tip;
      int trackX;
      int trackW;

      public boolean contains(double mx, double my) {
         return mx >= this.x && mx < this.x + this.w && my >= this.y && my < this.y + this.h;
      }

      public ThemedScreen.Hit tip(String... lines) {
         this.tip = List.of(lines);
         return this;
      }
   }

   private record Row(int h, ThemedScreen.RowDraw draw) {
   }

   public interface RowDraw {
      void draw(GuiGraphicsExtractor var1, int var2, int var3, int var4);
   }

   public static final class Section {
      final String title;
      final List<ThemedScreen.Row> rows = new ArrayList<>();

      Section(String title) {
         this.title = title;
      }

      int height() {
         int h = 20;

         for (ThemedScreen.Row r : this.rows) {
            h += r.h;
         }

         return h + 4;
      }
   }
}
