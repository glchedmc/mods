package dev.glchd.mobdeathground;
import dev.glchd.mobdeathground.core.*;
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
import static dev.glchd.mobdeathground.ChallengeMod.*;

public final class Challenge {

static final class Patch{ServerLevel level;Vec3 center;int type;long end;int radius;}
static final List<Patch> patches=new ArrayList<>();
static void create(ServerLevel l,LivingEntity e){
 int type=Logic.type(entityId(e));
 BlockState replacement=switch(type){
  case 0 -> Blocks.MOSS_BLOCK.defaultBlockState();
  case 1 -> Blocks.PACKED_ICE.defaultBlockState();
  case 2 -> Blocks.SLIME_BLOCK.defaultBlockState();
  case 3 -> Blocks.MAGMA_BLOCK.defaultBlockState();
  case 4 -> Blocks.SOUL_SOIL.defaultBlockState();
  default -> Blocks.HONEY_BLOCK.defaultBlockState();
 };
 BlockPos base=e.blockPosition().below();
 for(int i=0;i<4&&l.isLoaded(base)&&!natural(l.getBlockState(base));i++)base=base.below();
 int r=c().radius;
 for(int dx=-r;dx<=r;dx++)for(int dz=-r;dz<=r;dz++){
  if(dx*dx+dz*dz>r*r+1)continue;
  for(int dy=1;dy>=-1;dy--){
   BlockPos q=base.offset(dx,dy,dz);
   if(l.isLoaded(q)&&natural(l.getBlockState(q))&&l.getBlockState(q.above()).isAir()){
    change(l,q,replacement,c().duration*20);break;
   }
  }
 }
 Patch patch=new Patch();patch.level=l;patch.center=Vec3.atCenterOf(base).add(0,.5,0);
 patch.type=type;patch.end=c().ticks+c().duration*20L;patch.radius=r;
 if(patches.size()>=60)patches.remove(0);
 patches.add(patch);
 ring(l,patch.center,r+.5,ParticleTypes.WITCH);
 sound(l,patch.center,SoundEvents.AMETHYST_BLOCK_CHIME,.8f);
}
public static void kill(ServerPlayer p,LivingEntity killed){
 if(killed instanceof Enemy||(c().affectAllMobs&&killed instanceof Mob))create(p.level(),killed);
}
public static void death(LivingEntity e,DamageSource source){
 if(!c().enabled||!c().allDeaths||!(e.level() instanceof ServerLevel l))return;
 if(source.getEntity() instanceof ServerPlayer)return;
 if(e instanceof Enemy||(c().affectAllMobs&&e instanceof Mob))create(l,e);
}
static boolean inside(Patch q,Entity e){
 if(e.level()!=q.level)return false;
 double dx=e.getX()-q.center.x,dz=e.getZ()-q.center.z;
 return dx*dx+dz*dz<=(q.radius+.7)*(q.radius+.7)&&Math.abs(e.getY()-q.center.y)<1.8;
}
public static void serverTick(MinecraftServer s){
 patches.removeIf(q->q.end<=c().ticks);
 if(c().ticks%10!=0)return;
 for(Patch q:patches){
  BlockPos b=BlockPos.containing(q.center);if(!q.level.isLoaded(b))continue;
  if(c().ticks%20==0)ring(q.level,q.center,q.radius+.5,ParticleTypes.ENCHANT);
  for(ServerPlayer p:q.level.players()){
   if(!active(p)||!inside(q,p))continue;
   switch(q.type){
    case 0 -> {if(c().ticks%20==0)effect(p,MobEffects.REGENERATION,40,0);}
    case 1 -> effect(p,MobEffects.SPEED,30,0);
    case 2 -> effect(p,MobEffects.JUMP_BOOST,30,1);
    case 3 -> {if(c().ticks%20==0&&!p.hasEffect(MobEffects.FIRE_RESISTANCE))hurt(p,(float)intensity(p));}
    case 4 -> effect(p,MobEffects.SLOWNESS,30,0);
    default -> effect(p,MobEffects.RESISTANCE,30,0);
   }
  }
  for(Mob m:mobs(q.level,q.center,q.radius+2)){
   if(!inside(q,m))continue;
   if(q.type==0||q.type==2)effect(m,MobEffects.SLOWNESS,30,0);
   else if(q.type==1)effect(m,MobEffects.SPEED,30,0);
   else if(q.type==3&&c().ticks%20==0)hurt(m,2f*c().intensity/100f);
   else if(q.type==4||q.type==5)effect(m,MobEffects.WEAKNESS,30,0);
  }
 }
}
public static void clear(){patches.clear();}
public static List<String> hud(ServerPlayer p){
 for(Patch q:patches)if(inside(q,p))return List.of("Ground: "+Logic.NAMES[q.type],Logic.DESC[q.type],"Returns in "+time(q.end-c().ticks));
 int n=0;for(Patch q:patches)if(q.level==p.level()&&q.center.distanceTo(p.position())<32)n++;
 return List.of("Nearby changed patches: "+n);
}

public static void tick(ServerPlayer p,ChallengeMod.PlayerTrack t){}
public static void breakBlock(ServerPlayer p,BlockPos pos,BlockState state){}
public static boolean allowDamage(LivingEntity e,DamageSource source,float amount){return true;}
public static void damaged(LivingEntity e,DamageSource source,float amount){}
public static void leave(UUID id){}
public static void inactive(ServerPlayer p){}
public static void stop(){clear();}

}
