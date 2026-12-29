package dev.glchd.foodsize;
import dev.glchd.foodsize.core.*;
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
import static dev.glchd.foodsize.ChallengeMod.*;

public final class Challenge {

static final class S{
 String last="";int category=-1;long end;
 ItemStack using=ItemStack.EMPTY;int remaining;int count;
 ItemStack original=ItemStack.EMPTY;int food;
}
static final Map<UUID,S> states=new HashMap<>();
static S st(ServerPlayer p){return states.computeIfAbsent(p.getUUID(),k->new S());}
public static void tick(ServerPlayer p,PlayerTrack t){
 S s=st(p);
 boolean using=p.isUsingItem();
 ItemStack current=using?p.getUseItem():ItemStack.EMPTY;
 boolean food=using&&current.has(net.minecraft.core.component.DataComponents.FOOD);
 if(!food){
  if(!s.using.isEmpty()){
   boolean finished=s.remaining<=2;
   if(finished)eat(p,s,s.using.copy());
   s.using=ItemStack.EMPTY;
  }
 }else{
  s.using=current.copy();
  s.remaining=p.getUseItemRemainingTicks();
 }
 if(s.category>=0){
  if(c().ticks>=s.end){
   clearSize(p);s.category=-1;
   particles(p.level(),ParticleTypes.POOF,p.getX(),p.getY()+1,p.getZ(),12,.3);
  }else{
   apply(p,s.category);
  }
 }
}
static void eat(ServerPlayer p,S s,ItemStack food){
 String id=BuiltInRegistries.ITEM.getKey(food.getItem()).toString();
 int cat=Logic.category(id);
 boolean repeat=id.equals(s.last);
 s.last=id;
 if(repeat&&c().repeatPenalty){
  clearSize(p);s.category=-1;
  if(c().repeatDamage>0)hurt(p,(float)(c().repeatDamage*intensity(p)));
  effect(p,MobEffects.WEAKNESS,100,0);
  ring(p.level(),p.position(),1.2,ParticleTypes.WITCH);
  p.sendOverlayMessage(Component.literal("Same food again! You feel weak."));
  return;
 }
 s.category=cat;
 s.end=c().ticks+(long)(c().duration*20L);
 apply(p,cat);
 ring(p.level(),p.position(),1.2,ParticleTypes.HAPPY_VILLAGER);
 sound(p.level(),p.position(),SoundEvents.AMETHYST_BLOCK_CHIME,cat==0?.7f:1.5f);
 p.sendOverlayMessage(Component.literal(Logic.NAMES[cat]));
}
static void apply(ServerPlayer p,int cat){
 double target=1;
 switch(cat){
  case 0 -> target=1+(c().giantSize/100.0-1)*Math.sqrt(intensity(p));
  case 1 -> target=Math.max(.3,1-(1-c().tinySize/100.0)*Math.sqrt(intensity(p)));
  case 2 -> target=1.15;
  default -> target=.85;
 }
 target=Math.max(.3,Math.min(3,target));
 modifier(p,Attributes.SCALE,"food_scale",target-1,AttributeModifier.Operation.ADD_VALUE);
 modifier(p,Attributes.ATTACK_DAMAGE,"food_attack",cat==0?.5:cat==1?-.2:0,AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
 modifier(p,Attributes.MOVEMENT_SPEED,"food_speed",cat==0?-.15:cat==1?.2:cat==2?-.05:.1,AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
 if(cat==2)effect(p,MobEffects.RESISTANCE,30,0);
 if(cat==3)effect(p,MobEffects.JUMP_BOOST,30,1);
}
static void clearSize(ServerPlayer p){
 removeModifier(p,Attributes.SCALE,"food_scale");
 removeModifier(p,Attributes.ATTACK_DAMAGE,"food_attack");
 removeModifier(p,Attributes.MOVEMENT_SPEED,"food_speed");
}
public static void leave(UUID id){states.remove(id);}
public static void inactive(ServerPlayer p){
 if(states.containsKey(p.getUUID())){clearSize(p);states.remove(p.getUUID());}
}
public static void stop(){
 if(server()!=null)for(ServerPlayer p:server().getPlayerList().getPlayers())clearSize(p);
 states.clear();
}
public static void clear(){states.clear();}
public static List<String> hud(ServerPlayer p){
 S s=st(p);
 String last=s.last.isEmpty()?"None":s.last.substring(s.last.indexOf(':')+1).replace('_',' ');
 if(s.category<0)return List.of("Size: normal","Last food: "+last);
 return List.of(Logic.NAMES[s.category]+" - "+time(s.end-c().ticks),"Last food: "+last);
}

public static void serverTick(MinecraftServer s){}
public static void breakBlock(ServerPlayer p,BlockPos pos,BlockState state){}
public static boolean allowDamage(LivingEntity e,DamageSource source,float amount){return true;}
public static void damaged(LivingEntity e,DamageSource source,float amount){}
public static void kill(ServerPlayer p,LivingEntity killed){}
public static void death(LivingEntity e,DamageSource source){}

}
