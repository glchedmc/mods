package dev.glchd.shadowchallenge;
import dev.glchd.shadowchallenge.core.*;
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
import static dev.glchd.shadowchallenge.ChallengeMod.*;

public final class Challenge {

static final class S { ArrayDeque<Vec3> path=new ArrayDeque<>(); long cooldown; boolean armed; }
static final Map<UUID,S> states=new HashMap<>();
static S st(ServerPlayer p){return states.computeIfAbsent(p.getUUID(),k->new S());}
public static void tick(ServerPlayer p,PlayerTrack t){
 S s=st(p); ServerLevel l=p.level();
 if(t.moved>8||(!s.path.isEmpty()&&s.path.peekLast().distanceTo(p.position())>12)){s.path.clear();}
 s.path.addLast(p.position());
 int delay=(int)Logic.delayTicks(c().delay,intensity(p));
 while(s.path.size()>delay+1)s.path.removeFirst();
 if(s.path.size()<=delay)return;
 Vec3 shadow=s.path.peekFirst();
 if(c().ticks%2==0){
  for(int i=0;i<6;i++)particles(l,ParticleTypes.SOUL,shadow.x,shadow.y+.15+i*.3,shadow.z,1,.08);
  particles(l,ParticleTypes.LARGE_SMOKE,shadow.x,shadow.y+1.65,shadow.z,2,.1);
  if(c().showTrail){
   int j=0;
   for(Vec3 v:s.path){if(j++%10==0)particles(l,ParticleTypes.SMOKE,v.x,v.y+.1,v.z,1,.03);}
  }
 }
 double dist=shadow.distanceTo(p.position());
 if(dist>2)s.armed=true;
 if(s.armed&&dist<=c().radius&&c().ticks>=s.cooldown){
  hurt(p,(float)(c().damage*Math.min(2.0,intensity(p))));
  effect(p,MobEffects.SLOWNESS,40,0);
  ring(l,p.position(),1.5,ParticleTypes.SOUL_FIRE_FLAME);
  sound(l,p.position(),SoundEvents.ENDERMAN_TELEPORT,.6f);
  s.cooldown=c().ticks+60;
  s.path.clear();s.armed=false;
 }
}
public static void kill(ServerPlayer p,LivingEntity killed){
 if(c().killReward&&killed instanceof Enemy){
  S s=st(p);
  if(!s.path.isEmpty()){Vec3 v=s.path.peekFirst();ring(p.level(),v,1,ParticleTypes.END_ROD);}
  s.path.clear();s.armed=false;
 }
}
public static void leave(UUID id){states.remove(id);}
public static void inactive(ServerPlayer p){states.remove(p.getUUID());}
public static void clear(){states.clear();}
public static List<String> hud(ServerPlayer p){
 S s=st(p);
 int delay=(int)Logic.delayTicks(c().delay,intensity(p));
 if(s.path.size()<=delay)return List.of("Shadow appearing in "+time(delay+1-s.path.size()));
 return List.of("Shadow distance: "+fmt(s.path.peekFirst().distanceTo(p.position()))+" blocks",
  "Follows "+fmt(delay/20.0)+" seconds behind you");
}

public static void serverTick(MinecraftServer s){}
public static void breakBlock(ServerPlayer p,BlockPos pos,BlockState state){}
public static boolean allowDamage(LivingEntity e,DamageSource source,float amount){return true;}
public static void damaged(LivingEntity e,DamageSource source,float amount){}
public static void death(LivingEntity e,DamageSource source){}
public static void stop(){clear();}

}
