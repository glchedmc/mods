package dev.glchd.damageshockwave;
import dev.glchd.damageshockwave.core.*;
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
import static dev.glchd.damageshockwave.ChallengeMod.*;

public final class Challenge {

static final class S{float charge;long deadline;boolean bypass;}
static final Map<UUID,S> states=new HashMap<>();
static S st(ServerPlayer p){return states.computeIfAbsent(p.getUUID(),k->new S());}
public static boolean allowDamage(LivingEntity e,DamageSource source,float amount){
 if(!(e instanceof ServerPlayer p)||!active(p)||amount<=0)return true;
 S s=st(p);
 if(s.bypass)return true;
 if(source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY))return true;
 float stored=amount*c().storedPercent/100f;
 float immediate=amount-stored;
 if(s.charge<=0)s.deadline=c().ticks+c().holdSeconds*20L;
 s.charge+=stored;
 if(immediate>0){
  s.bypass=true;
  try{p.hurtServer(p.level(),source,immediate);}
  finally{s.bypass=false;}
 }
 particles(p.level(),ParticleTypes.ELECTRIC_SPARK,p.getX(),p.getY()+1,p.getZ(),10,.4);
 return false;
}
public static void tick(ServerPlayer p,PlayerTrack t){
 S s=st(p);
 if(s.charge<=0)return;
 if(t.jumped){release(p,s,false);return;}
 if(c().ticks>=s.deadline||s.charge>=c().capacity){
  release(p,s,true);
  return;
 }
 if(c().ticks%10==0){
  double progress=Math.min(1,s.charge/c().capacity);
  particles(p.level(),ParticleTypes.ELECTRIC_SPARK,p.getX(),p.getY()+1,p.getZ(),2+(int)(progress*8),.35);
 }
}
static void release(ServerPlayer p,S s,boolean overload){
 float charge=s.charge;s.charge=0;s.deadline=0;
 ServerLevel l=p.level();
 double r=c().radius;
 for(Mob m:mobs(l,p.position(),r)){
  float dmg=Logic.wave(charge,intensity(p));
  m.hurtServer(l,l.damageSources().indirectMagic(p,p),dmg);
  if(c().knockback){
   Vec3 d=m.position().subtract(p.position());
   Vec3 h=new Vec3(d.x,0,d.z).normalize();
   launch(m,new Vec3(h.x*.8,.35,h.z*.8));
  }
 }
 ring(l,p.position(),r,overload?ParticleTypes.FLAME:ParticleTypes.END_ROD);
 ring(l,p.position(),r*.5,ParticleTypes.ELECTRIC_SPARK);
 sound(l,p.position(),SoundEvents.AMETHYST_BLOCK_CHIME,overload?.5f:1.4f);
 if(overload){
  float backlash=(float)(charge*.5*intensity(p));
  s.bypass=true;
  try{p.hurtServer(l,l.damageSources().magic(),backlash);}
  finally{s.bypass=false;}
  p.sendOverlayMessage(Component.literal("Charge overloaded!"));
 }else p.sendOverlayMessage(Component.literal("Shockwave released!"));
}
public static void leave(UUID id){states.remove(id);}
public static void inactive(ServerPlayer p){states.remove(p.getUUID());}
public static void clear(){states.clear();}
public static List<String> hud(ServerPlayer p){
 S s=st(p);
 if(s.charge<=0)return List.of("Stored charge: "+bar(0,c().capacity));
 return List.of("Stored charge: "+bar(s.charge,c().capacity)+" "+fmt(s.charge)+"/"+c().capacity,
 "Jump to release in "+time(s.deadline-c().ticks));
}

public static void serverTick(MinecraftServer s){}
public static void breakBlock(ServerPlayer p,BlockPos pos,BlockState state){}
public static void damaged(LivingEntity e,DamageSource source,float amount){}
public static void kill(ServerPlayer p,LivingEntity killed){}
public static void death(LivingEntity e,DamageSource source){}
public static void stop(){clear();}

}
