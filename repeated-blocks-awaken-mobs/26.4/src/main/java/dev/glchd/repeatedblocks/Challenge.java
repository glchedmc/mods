package dev.glchd.repeatedblocks;
import dev.glchd.repeatedblocks.core.*;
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
import static dev.glchd.repeatedblocks.ChallengeMod.*;

public final class Challenge {

static final class S{String block="";int count;long last;}
static final Map<UUID,S> states=new HashMap<>();
static S st(ServerPlayer p){return states.computeIfAbsent(p.getUUID(),k->new S());}
static int limit(ServerPlayer p){return Logic.limit(c().limit,intensity(p));}
public static void breakBlock(ServerPlayer p,BlockPos pos,BlockState state){
 if(state.isAir())return;
 S s=st(p);String id=blockId(state);
 if(id.equals(s.block))s.count++;
 else{
  s.block=id;
  s.count=c().varietyReduces?1:Math.max(1,s.count);
 }
 s.last=c().ticks;
 Vec3 at=Vec3.atCenterOf(pos);ServerLevel l=p.level();
 int lim=limit(p);
 if(s.count>=lim-2)particles(l,ParticleTypes.ANGRY_VILLAGER,at.x,at.y+.6,at.z,2,.3);
 if(s.count<lim)return;
 s.count=0;
 int near=0;
 for(Mob m:mobs(l,p.position(),32))if(m.entityTags().contains("glchd_awakened"))near++;
 if(near>=c().maxMobs){
  effect(p,MobEffects.MINING_FATIGUE,100,0);
  ring(l,at,1.5,ParticleTypes.WITCH);
  p.sendOverlayMessage(Component.literal("Too many awakened mobs nearby!"));
  return;
 }
 BlockPos spawn=findSpawn(p,pos);
 EntityType<? extends Mob> type=l.dimension()==Level.NETHER?EntityTypes.MAGMA_CUBE:
   l.dimension()==Level.END?EntityTypes.ENDERMAN:
   (l.getRandom().nextInt(3)==0?EntityTypes.SKELETON:EntityTypes.ZOMBIE);
 Mob m=type.spawn(l,spawn,EntitySpawnReason.EVENT);
 if(m==null)return;
 m.addTag("glchd_awakened");
 m.setTarget(p);
 m.setCustomName(Component.literal("Awakened "+state.getBlock().getName().getString()));
 m.setCustomNameVisible(true);
 particles(l,new BlockParticleOption(ParticleTypes.BLOCK,state),spawn.getX()+.5,spawn.getY()+1,spawn.getZ()+.5,30,.5);
 ring(l,Vec3.atBottomCenterOf(spawn),1.3,ParticleTypes.FLAME);
 sound(l,at,SoundEvents.ENDERMAN_TELEPORT,1.2f);
}
static BlockPos findSpawn(ServerPlayer p,BlockPos broken){
 ServerLevel l=p.level();
 List<BlockPos> choices=new ArrayList<>();
 for(int r=1;r<=3;r++)for(int dx=-r;dx<=r;dx++)for(int dz=-r;dz<=r;dz++)for(int dy=0;dy<=2;dy++){
  BlockPos q=p.blockPosition().offset(dx,dy,dz);
  if(!l.isLoaded(q))continue;
  if(l.getBlockState(q).isAir()&&l.getBlockState(q.above()).isAir()&&!l.getBlockState(q.below()).isAir()
    &&l.getBlockState(q.below()).getFluidState().isEmpty())choices.add(q);
 }
 if(choices.isEmpty())return p.blockPosition();
 return choices.get(l.getRandom().nextInt(choices.size()));
}
public static void death(LivingEntity e,DamageSource source){
 if(c().enabled&&c().spawnRewards&&e.entityTags().contains("glchd_awakened")&&e.level() instanceof ServerLevel l)
  ExperienceOrb.award(l,e.position(),3);
}
public static void tick(ServerPlayer p,PlayerTrack t){
 S s=st(p);
 if(s.count>0&&c().ticks-s.last>=c().fadeSeconds*20L){s.count=0;s.block="";}
}
public static void leave(UUID id){states.remove(id);}
public static void clear(){states.clear();}
public static List<String> hud(ServerPlayer p){
 S s=st(p);
 if(s.block.isEmpty())return List.of("Vary the blocks you break");
 String n=s.block.substring(s.block.indexOf(':')+1).replace('_',' ');
 return List.of("Breaking: "+n,"Repetition "+bar(s.count,limit(p))+" "+s.count+"/"+limit(p));
}

public static void serverTick(MinecraftServer s){}
public static boolean allowDamage(LivingEntity e,DamageSource source,float amount){return true;}
public static void damaged(LivingEntity e,DamageSource source,float amount){}
public static void kill(ServerPlayer p,LivingEntity killed){}
public static void inactive(ServerPlayer p){}
public static void stop(){clear();}

}
