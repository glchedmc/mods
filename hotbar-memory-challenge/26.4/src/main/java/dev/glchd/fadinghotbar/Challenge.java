package dev.glchd.fadinghotbar;
import dev.glchd.fadinghotbar.core.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.particles.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import static dev.glchd.fadinghotbar.ChallengeMod.*;

public final class Challenge {

static DustParticleOptions dust(int color){return new DustParticleOptions(color&0xFFFFFF,1.2f);}
static void overlay(ServerPlayer p,String text){p.sendOverlayMessage(Component.literal(text));}
static String dimOf(Level l){return l.dimension().identifier().toString();}
static boolean boss(Entity e){
 String id=entityId(e);
 return id.equals("minecraft:ender_dragon")||id.equals("minecraft:wither")||id.equals("minecraft:elder_guardian")||id.equals("minecraft:warden");
}
static Entity findEntity(UUID id){
 if(server()==null)return null;
 return findLoaded(id);
}
static Entity findLoaded(UUID id){
 for(ServerLevel l:server().getAllLevels()){
  Entity e=l.getEntity(id);
  if(e!=null)return e;
 }
 return null;
}
static Vec3 flat(Vec3 from,Vec3 to){
 Vec3 d=new Vec3(to.x-from.x,0,to.z-from.z);
 return d.lengthSqr()<1e-6?new Vec3(1,0,0):d.normalize();
}

static final class Slot{Item item;double age;long until;int count,damage;int locks;}
static final class S{
 Slot[] slots=new Slot[9];long denied;
 S(){for(int i=0;i<9;i++)slots[i]=new Slot();}
}
static final Map<UUID,S> states=new HashMap<>();
// Locked items are tracked by identity so moving them into the offhand does not bypass a lock.
static final class Lock{ItemStack stack;Item item;long until;}
static final Map<UUID,List<Lock>> moving=new HashMap<>();
static S st(ServerPlayer p){return states.computeIfAbsent(p.getUUID(),k->new S());}
static boolean locked(S s,int slot,ItemStack stack){
 return slot>=0&&slot<9&&!stack.isEmpty()&&s.slots[slot].item==stack.getItem()&&s.slots[slot].until>c().ticks;
}
static void denied(ServerPlayer p,int slot){
 S s=st(p);if(c().ticks<s.denied)return;s.denied=c().ticks+20;
 overlay(p,"This item has faded. It unlocks in "+time(s.slots[slot].until-c().ticks)+".");
 sound(p.level(),p.position(),SoundEvents.NOTE_BLOCK_BASS.value(),.6f);
}
static net.minecraft.world.InteractionResult interact(ServerPlayer p,net.minecraft.world.InteractionHand hand){
 ItemStack stack=p.getItemInHand(hand);S s=st(p);
 if(hand==net.minecraft.world.InteractionHand.MAIN_HAND){
  sync(p,p.getInventory().getSelectedSlot());
  int slot=p.getInventory().getSelectedSlot();
  if(locked(s,slot,stack)){denied(p,slot);return net.minecraft.world.InteractionResult.FAIL;}
  if(!stack.isEmpty())refresh(p,slot);
 }else{
  for(Lock lock:moving.getOrDefault(p.getUUID(),List.of())){
   if(lock.until>c().ticks&&lock.stack==stack){
    overlay(p,"This item has faded. It unlocks in "+time(lock.until-c().ticks)+".");
    return net.minecraft.world.InteractionResult.FAIL;
   }
  }
 }
 return net.minecraft.world.InteractionResult.PASS;
}
static double limit(ServerPlayer p){return Math.max(200,c().fadeSeconds*20.0/Math.sqrt(intensity(p)));}
static void sync(ServerPlayer p,int i){
 S s=st(p);Slot x=s.slots[i];ItemStack stack=p.getInventory().getItem(i);
 if(stack.isEmpty()){x.item=null;x.age=0;x.until=0;x.count=0;return;}
 if(x.item!=stack.getItem()){
  x.item=stack.getItem();x.age=0;x.until=0;x.count=stack.getCount();x.damage=stack.getDamageValue();
 }
}
static void refresh(ServerPlayer p,int i){
 if(i<0||i>=9)return;
 sync(p,i);S s=st(p);Slot x=s.slots[i];
 if(x.item!=null&&x.until<=c().ticks)x.age=0;
}
public static void breakBlock(ServerPlayer p,BlockPos pos,BlockState state){refresh(p,p.getInventory().getSelectedSlot());}
public static boolean allowDamage(LivingEntity e,DamageSource source,float amount){
 if(source.getEntity() instanceof ServerPlayer p&&source.getDirectEntity()==p&&active(p)){
  int slot=p.getInventory().getSelectedSlot();
  if(locked(st(p),slot,p.getMainHandItem())){denied(p,slot);return false;}
 }
 return true;
}
public static void damaged(LivingEntity e,DamageSource source,float amount){
 if(source.getEntity() instanceof ServerPlayer p&&active(p)&&e!=p)refresh(p,p.getInventory().getSelectedSlot());
}
public static void kill(ServerPlayer p,LivingEntity killed){
 if(c().killRefresh){
  for(Slot x:st(p).slots)if(x.until<=c().ticks)x.age=0;
  particles(p.level(),dust(c().effectColor),p.getX(),p.getY()+1,p.getZ(),20,.6);
 }
}
public static void tick(ServerPlayer p,PlayerTrack t){
 S s=st(p);ServerLevel l=p.level();long now=c().ticks;
 int selected=p.getInventory().getSelectedSlot();
 double lim=limit(p);

 // Preserve locks when a locked stack is moved to another hotbar slot.
 Map<Integer,Lock> transferred=new HashMap<>();
 List<Lock> carry=moving.computeIfAbsent(p.getUUID(),k->new ArrayList<>());
 carry.removeIf(k->k.until<=now);
 for(int i=0;i<9;i++){
  ItemStack stack=p.getInventory().getItem(i);
  for(Lock k:carry)if(k.stack==stack&&!stack.isEmpty())transferred.put(i,k);
 }

 for(int i=0;i<9;i++){
  Slot x=s.slots[i];ItemStack stack=p.getInventory().getItem(i);
  boolean swapped=x.item!=(stack.isEmpty()?null:stack.getItem());
  if(swapped){
   sync(p,i);
   Lock k=transferred.get(i);
   if(k!=null){x.until=k.until;x.age=lim;}
  }
  if(stack.isEmpty())continue;
  if(x.until>0){
   if(now>=x.until){
    x.until=0;x.age=0;
    overlay(p,"Hotbar slot "+(i+1)+" is available again: "+stack.getHoverName().getString());
    sound(l,p.position(),SoundEvents.AMETHYST_BLOCK_CHIME,1.5f);
    particles(l,dust(c().effectColor),p.getX(),p.getY()+1,p.getZ(),10,.35);
    if(!sharesLockedType(s,stack))p.getCooldowns().removeCooldown(p.getCooldowns().getCooldownGroup(stack));
   }
  }else{
   if(i==selected){
    boolean used=stack.getCount()<x.count||stack.getDamageValue()!=x.damage||p.isUsingItem();
    if(used)x.age=0;
   }
   double before=x.age;
   x.age+=(i==selected&&c().holdingHelps)?.5:1.0;
   if(before<lim*.75&&x.age>=lim*.75&&i==selected)
     overlay(p,stack.getHoverName().getString()+" is fading. Use it to keep it available.");
   if(x.age>=lim){
    boolean canLock=true;
    if(c().protectLast){
     int available=0;
     for(int j=0;j<9;j++){
      ItemStack o=p.getInventory().getItem(j);
      if(!o.isEmpty()&&!locked(s,j,o))available++;
     }
     // Keep one occupied slot usable, preferring the selected item.
     if(available<=1){canLock=false;x.age=lim*.5;}
    }
    if(canLock){
     x.until=now+c().lockSeconds*20L;
     carry.add(newLock(stack,x.until));
     p.getCooldowns().addCooldown(stack,c().lockSeconds*20);
     if(i==selected&&p.isUsingItem())p.stopUsingItem();
     overlay(p,"Slot "+(i+1)+" faded: "+stack.getHoverName().getString()+" locked for "+c().lockSeconds+"s");
     sound(l,p.position(),SoundEvents.CANDLE_EXTINGUISH,.8f);
     particles(l,ParticleTypes.SMOKE,p.getX(),p.getY()+1.2,p.getZ(),12,.35);
     ring(l,p.position(),.9,dust(c().effectColor));
    }
   }
  }
  x.count=stack.getCount();x.damage=stack.getDamageValue();
 }
 if(now%20==0){
  for(int i=0;i<9;i++){
   if(s.slots[i].until>now&&s.slots[i].until-now>0){
    particles(l,dust(c().effectColor),p.getX(),p.getY()+2.1,p.getZ(),1,.15);
    break;
   }
  }
 }
}
static Lock newLock(ItemStack stack,long until){Lock k=new Lock();k.stack=stack;k.item=stack.getItem();k.until=until;return k;}
static boolean sharesLockedType(S s,ItemStack stack){
 for(int i=0;i<9;i++)if(s.slots[i].item==stack.getItem()&&s.slots[i].until>c().ticks)return true;
 return false;
}
public static void leave(UUID id){
 if(server()!=null){ServerPlayer p=server().getPlayerList().getPlayer(id);if(p!=null)release(p);}
 states.remove(id);moving.remove(id);
}
static void release(ServerPlayer p){
 S s=states.get(p.getUUID());if(s==null)return;
 for(int i=0;i<9;i++){
  if(s.slots[i].until>c().ticks&&s.slots[i].item!=null){
   ItemStack stack=new ItemStack(s.slots[i].item);
   p.getCooldowns().removeCooldown(p.getCooldowns().getCooldownGroup(stack));
  }
 }
}
public static void inactive(ServerPlayer p){release(p);states.remove(p.getUUID());moving.remove(p.getUUID());}
public static void stop(){
 if(server()!=null)for(ServerPlayer p:server().getPlayerList().getPlayers())release(p);
 clear();
}
public static void clear(){states.clear();moving.clear();}
public static List<String> hud(ServerPlayer p){
 S s=st(p);int i=p.getInventory().getSelectedSlot();Slot x=s.slots[i];
 int lockedCount=0;double worst=0;int worstSlot=-1;
 for(int j=0;j<9;j++){
  Slot a=s.slots[j];
  if(a.until>c().ticks)lockedCount++;
  else if(a.item!=null&&a.age>worst){worst=a.age;worstSlot=j;}
 }
 String held="Selected slot: "+(p.getMainHandItem().isEmpty()?"empty":x.until>c().ticks?"LOCKED "+time(x.until-c().ticks):"fresh "+bar(limit(p)-x.age,limit(p)));
 String next=worstSlot<0?"Use and rotate your hotbar items":"Next to fade: slot "+(worstSlot+1)+" in "+time((long)(limit(p)-worst));
 return List.of(held,next,"Locked slots: "+lockedCount);
}

public static void init(){

 net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.register((player,level,hand,hit)->{
  if(!(player instanceof ServerPlayer p)||level.isClientSide()||!active(p))return net.minecraft.world.InteractionResult.PASS;
  return interact(p,hand);
 });
 net.fabricmc.fabric.api.event.player.UseItemCallback.EVENT.register((player,level,hand)->{
  if(!(player instanceof ServerPlayer p)||level.isClientSide()||!active(p))return net.minecraft.world.InteractionResult.PASS;
  return interact(p,hand);
 });
 net.fabricmc.fabric.api.event.player.UseEntityCallback.EVENT.register((player,level,hand,entity,hit)->{
  if(!(player instanceof ServerPlayer p)||level.isClientSide()||!active(p))return net.minecraft.world.InteractionResult.PASS;
  return interact(p,hand);
 });
 net.fabricmc.fabric.api.event.player.AttackBlockCallback.EVENT.register((player,level,hand,pos,dir)->{
  if(!(player instanceof ServerPlayer p)||level.isClientSide()||!active(p))return net.minecraft.world.InteractionResult.PASS;
  int slot=p.getInventory().getSelectedSlot();
  if(locked(st(p),slot,p.getMainHandItem())){denied(p,slot);return net.minecraft.world.InteractionResult.FAIL;}
  refresh(p,slot);
  return net.minecraft.world.InteractionResult.PASS;
 });
 net.fabricmc.fabric.api.event.player.AttackEntityCallback.EVENT.register((player,level,hand,entity,hit)->{
  if(!(player instanceof ServerPlayer p)||level.isClientSide()||!active(p))return net.minecraft.world.InteractionResult.PASS;
  int slot=p.getInventory().getSelectedSlot();
  if(locked(st(p),slot,p.getMainHandItem())){denied(p,slot);return net.minecraft.world.InteractionResult.FAIL;}
  refresh(p,slot);
  return net.minecraft.world.InteractionResult.PASS;
 });
 net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents.BEFORE.register((level,player,pos,state,be)->{
  if(player instanceof ServerPlayer p&&active(p)){
   int slot=p.getInventory().getSelectedSlot();
   if(locked(st(p),slot,p.getMainHandItem())){denied(p,slot);return false;}
  }
  return true;
 });

}

public static void serverTick(MinecraftServer s){}
public static void death(LivingEntity e,DamageSource source){}

public static void reset(){clear();}
}
