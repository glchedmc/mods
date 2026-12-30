package dev.glchd.animalhealth;
import dev.glchd.animalhealth.core.*;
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
import static dev.glchd.animalhealth.ChallengeMod.*;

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

record Feeding(ServerPlayer p,net.minecraft.world.entity.animal.Animal a,net.minecraft.world.InteractionHand hand,Item item,int count){}
static final List<Feeding> pending=new ArrayList<>();
static final Map<UUID,Long> cooldowns=new HashMap<>();
static final Map<UUID,double[]> totals=new HashMap<>();
static boolean sharing;
static double[] total(ServerPlayer p){return totals.computeIfAbsent(p.getUUID(),k->new double[2]);}
static boolean animal(LivingEntity e){return e instanceof net.minecraft.world.entity.animal.Animal&&!(e instanceof Enemy);}
public static void damaged(LivingEntity e,DamageSource source,float amount){
 if(sharing||!c().enabled||amount<=0||!animal(e)||!(e.level() instanceof ServerLevel l))return;
 ServerPlayer target=null;
 if(source.getEntity() instanceof ServerPlayer p&&active(p))target=p;
 else if(c().environmentDamage&&source.getEntity()==null){
  double best=Double.MAX_VALUE;
  for(ServerPlayer p:l.players()){
   if(!active(p))continue;
   double d=p.distanceToSqr(e);
   if(d<=c().radius*c().radius&&d<best){best=d;target=p;}
  }
 }
 if(target==null)return;
 float damage=Logic.shared(amount,c().sharedPercent,intensity(target));
 if(c().protectFromDeath)damage=Math.min(damage,Math.max(0,target.getHealth()-1));
 if(damage<=0)return;
 sharing=true;
 try{
  float before=target.getHealth();
  // Magic damage transfers the shared pain even immediately after the player's own attack.
  hurt(target,damage);
  double dealt=Math.max(0,before-target.getHealth());
  total(target)[0]+=dealt;
  line(l,e.position().add(0,e.getBbHeight()*.6,0),target.position().add(0,1,0),dust(c().damageColor));
  particles(l,dust(c().damageColor),e.getX(),e.getY()+e.getBbHeight()*.6,e.getZ(),10,.3);
  overlay(target,"Shared pain: you felt "+fmt(dealt/2.0)+" hearts of your animal's damage.");
 }finally{sharing=false;}
}
public static void serverTick(MinecraftServer s){
 for(Feeding f:pending){
  ServerPlayer p=f.p;
  if(!active(p)||!f.a.isAlive()||p.level()!=f.a.level())continue;
  ItemStack after=p.getItemInHand(f.hand);
  boolean consumed=after.getItem()!=f.item||after.getCount()<f.count;
  // Creative players do not consume food; recognize accepted vanilla feeding interactions.
  if(p.isCreative())consumed=f.a.isInLove()||f.a.isBaby();
  if(!consumed)continue;
  if(cooldowns.getOrDefault(f.a.getUUID(),0L)>c().ticks){
   overlay(p,"This animal can heal you again in "+time(cooldowns.get(f.a.getUUID())-c().ticks)+".");
   continue;
  }
  float before=p.getHealth();
  p.heal((float)c().feedHealing);
  double healed=Math.max(0,p.getHealth()-before);
  total(p)[1]+=healed;
  cooldowns.put(f.a.getUUID(),c().ticks+c().feedCooldown*20L);
  ServerLevel l=p.level();
  line(l,f.a.position().add(0,f.a.getBbHeight()*.6,0),p.position().add(0,1,0),dust(c().effectColor));
  particles(l,ParticleTypes.HEART,f.a.getX(),f.a.getY()+f.a.getBbHeight()+.2,f.a.getZ(),5,.3);
  sound(l,p.position(),SoundEvents.AMETHYST_BLOCK_CHIME,1.4f);
  overlay(p,healed>0?"Feeding the animal restored "+fmt(healed/2.0)+" hearts.":"Your animal bond is healthy.");
 }
 pending.clear();
 if(c().ticks%200==0)cooldowns.values().removeIf(v->v<=c().ticks);
}
public static void leave(UUID id){totals.remove(id);pending.removeIf(f->f.p.getUUID().equals(id));}
public static void inactive(ServerPlayer p){leave(p.getUUID());}
public static void clear(){pending.clear();cooldowns.clear();totals.clear();sharing=false;}
public static List<String> hud(ServerPlayer p){
 double[] t=total(p);
 return List.of("Animal damage shared: "+fmt(c().sharedPercent*intensity(p))+"%",
  "Shared damage taken: "+fmt(t[0]/2)+" hearts",
  "Healing from feeding: "+fmt(t[1]/2)+" hearts");
}

public static void init(){

 net.fabricmc.fabric.api.event.player.UseEntityCallback.EVENT.register((player,level,hand,entity,hit)->{
  if(player instanceof ServerPlayer p&&!level.isClientSide()&&active(p)
     &&entity instanceof net.minecraft.world.entity.animal.Animal a&&a.isAlive()){
   ItemStack stack=p.getItemInHand(hand);
   if(!stack.isEmpty()&&a.isFood(stack)&&(!a.isBaby()||c().healBabyFood)){
    pending.add(new Feeding(p,a,hand,stack.getItem(),stack.getCount()));
   }
  }
  return net.minecraft.world.InteractionResult.PASS;
 });

}

public static void tick(ServerPlayer p,ChallengeMod.PlayerTrack t){}
public static void breakBlock(ServerPlayer p,BlockPos pos,BlockState state){}
public static boolean allowDamage(LivingEntity e,DamageSource source,float amount){return true;}
public static void kill(ServerPlayer p,LivingEntity killed){}
public static void death(LivingEntity e,DamageSource source){}
public static void stop(){clear();}

public static void reset(){clear();}
}
