package dev.glchd.crumblingfootsteps;
import dev.glchd.crumblingfootsteps.core.*;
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
import static dev.glchd.crumblingfootsteps.ChallengeMod.*;

public final class Challenge {

static final class Pending{ServerLevel level;BlockPos pos;long due;UUID player;}
static final List<Pending> pending=new ArrayList<>();
static final Map<String,Long> safeUntil=new HashMap<>();
static String key(ServerLevel l,BlockPos p){return l.dimension().identifier()+"/"+p.asLong();}
public static void tick(ServerPlayer p,PlayerTrack t){
 if(!p.onGround()||p.isPassenger()||(c().sneakSafe&&p.isShiftKeyDown()))return;
 ServerLevel l=p.level();BlockPos ground=p.getOnPos();
 for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++){
  int d=Math.abs(dx)+Math.abs(dz);
  if(c().shape==0&&d!=0)continue;
  if(c().shape==1&&d>1)continue;
  BlockPos pos=ground.offset(dx,0,dz);
  if(!l.isLoaded(pos)||!natural(l.getBlockState(pos))||findChange(l,pos)!=null)continue;
  String k=key(l,pos);
  Long safe=safeUntil.get(k);
  if(safe!=null&&safe>c().ticks)continue;
  boolean exists=false;
  for(Pending q:pending)if(q.level==l&&q.pos.equals(pos)){exists=true;break;}
  if(exists||pending.size()>500)continue;
  Pending q=new Pending();q.level=l;q.pos=pos.immutable();q.player=p.getUUID();
  q.due=c().ticks+Math.max(10,(int)Math.round(c().crumbleDelay*20.0/Math.sqrt(intensity(p))));
  pending.add(q);
  // Reserve initial duration through the delayed removal below.
  started.put(k,c().ticks);
 }
}
static final Map<String,Long> started=new HashMap<>();
public static void serverTick(MinecraftServer server){
 Iterator<Pending> it=pending.iterator();
 while(it.hasNext()){
  Pending q=it.next();ServerLevel l=q.level;
  ServerPlayer p=server.getPlayerList().getPlayer(q.player);
  if(!l.isLoaded(q.pos)){it.remove();started.remove(key(l,q.pos));continue;}
  if(p!=null&&active(p)&&c().sneakSafe&&p.isShiftKeyDown()&&p.level()==l&&p.getOnPos().equals(q.pos)){
   q.due=Math.max(q.due,c().ticks+10);
  }
  String k=key(l,q.pos);
  if(c().ticks>=q.due){
   l.destroyBlockProgress(progressId(q.pos),q.pos,-1);
   if(change(l,q.pos,Blocks.AIR.defaultBlockState(),c().restoreSeconds*20)){
    Vec3 center=Vec3.atCenterOf(q.pos);
    particles(l,new BlockParticleOption(ParticleTypes.BLOCK,Blocks.DIRT.defaultBlockState()),center.x,center.y+.5,center.z,12,.3);
    if(c().catchFall){
     for(ServerPlayer pl:l.players()){
      if(pl.distanceToSqr(center)<5)effect(pl,MobEffects.SLOW_FALLING,30,0);
     }
    }
    safeUntil.put(k,c().ticks+c().restoreSeconds*20L+20);
   }
   started.remove(k);it.remove();
  }else if(c().ticks%2==0){
   long begin=started.getOrDefault(k,c().ticks);
   int progress=(int)Math.min(9,Math.max(0,(c().ticks-begin)*10/Math.max(1,q.due-begin)));
   l.destroyBlockProgress(progressId(q.pos),q.pos,progress);
   if(c().ticks%10==0)particles(l,ParticleTypes.SMOKE,q.pos.getX()+.5,q.pos.getY()+1.05,q.pos.getZ()+.5,2,.25);
  }
 }
 if(c().ticks%200==0)safeUntil.entrySet().removeIf(e->e.getValue()<c().ticks);
}
static int progressId(BlockPos p){return -1000000-(int)(p.asLong()&0xFFFFF);}
public static void clear(){
 for(Pending q:pending)if(q.level.isLoaded(q.pos))q.level.destroyBlockProgress(progressId(q.pos),q.pos,-1);
 pending.clear();started.clear();safeUntil.clear();
}
public static List<String> hud(ServerPlayer p){
 long restoring=0;
 return List.of("Cracking blocks: "+pending.size(),"Missing blocks: "+c().changes.size(),
 p.isShiftKeyDown()&&c().sneakSafe?"Sneaking: ground is stable":"Keep moving or sneak");
}

public static void breakBlock(ServerPlayer p,BlockPos pos,BlockState state){}
public static boolean allowDamage(LivingEntity e,DamageSource source,float amount){return true;}
public static void damaged(LivingEntity e,DamageSource source,float amount){}
public static void kill(ServerPlayer p,LivingEntity killed){}
public static void death(LivingEntity e,DamageSource source){}
public static void leave(UUID id){}
public static void inactive(ServerPlayer p){}
public static void stop(){clear();}

}
