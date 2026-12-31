package dev.glchd.momentummining.client;
public final class HubControl {
 private HubControl(){}
 public static boolean isEnabled(){return ModClient.c().enabled;}
 public static void setEnabled(boolean on){ModClient.setActive(on);}
}
