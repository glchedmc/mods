package dev.glchd.biomerules;
import dev.glchd.biomerules.core.*;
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
import static dev.glchd.biomerules.ChallengeMod.*;

public final class Challenge {

static final class S{int rule=-1;long entered;String biome="";int still;}
static final Map<UUID,S> states=new HashMap<>();
static S st(ServerPlayer p){return states.computeIfAbsent(p.getUUID(),k->new S());}
static void update(ServerPlayer p){
 S s=st(p);
 String id=p.level().getBiome(p.blockPosition()).unwrapKey().map(k->k.identifier().getPath()).orElse("plains");
 int rule=Logic.rule(id,p.level().dimension()==Level.NETHER,p.level().dimension()==Level.END);
 if(rule!=s.rule){
  s.rule=rule;s.entered=c().ticks;s.still=0;
  particles(p.level(),ParticleTypes.END_ROD,p.getX(),p.getY()+1,p.getZ(),12,.5);
  sound(p.level(),p.position(),SoundEvents.AMETHYST_BLOCK_CHIME,1f);
 }
 s.biome=id.replace('_',' ');
}
public static void tick(ServerPlayer p,PlayerTrack t){
 update(p);S s=st(p);
 if(t.moved<.015)s.still++;else s.still=0;
 if(c().ticks-s.entered<c().adaptation*20L)return;
 ServerLevel l=p.level();double in=intensity(p);
 if(c().ticks%20!=0)return;
 int amp=Logic.amp(in);
 switch(s.rule){
  case 1 -> {
   p.causeFoodExhaustion((float)(p.isSprinting()?.12:.04)*(float)in);
   if(c().advantages&&p.isInWater())effect(p,MobEffects.SPEED,60,1);
   particles(l,ParticleTypes.ASH,p.getX(),p.getY()+1,p.getZ(),5,.6);
  }
  case 2 -> {
   if(s.still>=60){
    hurt(p,(float)in);
    effect(p,MobEffects.SLOWNESS,40,amp);
    ring(l,p.position(),1,ParticleTypes.SNOWFLAKE);
   }
   if(c().advantages&&p.isSprinting())effect(p,MobEffects.JUMP_BOOST,40,0);
  }
  case 3 -> {
   if(p.getY()<80)effect(p,MobEffects.MINING_FATIGUE,40,0);
   if(c().advantages&&p.getY()>=80)effect(p,MobEffects.SLOW_FALLING,40,0);
  }
  case 4 -> {
   if(!p.isInWater())p.causeFoodExhaustion((float).06*(float)in);
   if(c().advantages&&p.isInWater())effect(p,MobEffects.SPEED,60,0);
  }
  case 5 -> {
   if(p.isSprinting()){
    effect(p,MobEffects.SLOWNESS,30,0);
    particles(l,ParticleTypes.SPORE_BLOSSOM_AIR,p.getX(),p.getY()+1,p.getZ(),5,.4);
   }
   if(c().advantages&&p.getFoodData().getFoodLevel()>=18&&p.getHealth()<p.getMaxHealth()&&c().ticks%100==0)p.heal(1);
  }
  case 6 -> {
   if(!p.isShiftKeyDown()&&s.still>40){
    for(Mob m:mobs(l,p.position(),12))effect(m,MobEffects.SPEED,60,amp);
    ring(l,p.position(),1.4,ParticleTypes.FLAME);
   }
   if(c().advantages&&p.isShiftKeyDown())effect(p,MobEffects.RESISTANCE,40,0);
  }
  case 7 -> {
   if(c().advantages)effect(p,MobEffects.JUMP_BOOST,40,1);
   if((c().ticks/20)%Math.max(5,15-amp*3)==0){
    for(Mob m:mobs(l,p.position(),16)){
     double a=l.getRandom().nextDouble()*Math.PI*2;
     Vec3 target=p.position().add(Math.cos(a)*5,0,Math.sin(a)*5);
     BlockPos b=BlockPos.containing(target);
     if(l.isLoaded(b)&&l.getBlockState(b).isAir()&&l.getBlockState(b.above()).isAir()
       &&!l.getBlockState(b.below()).isAir()&&l.getBlockState(b.below()).getFluidState().isEmpty()){
       line(l,m.position().add(0,1,0),target.add(0,1,0),ParticleTypes.PORTAL);
       m.teleportTo(target.x,target.y,target.z);
       break;
     }
    }
   }
  }
  default -> {}
 }
}
public static void breakBlock(ServerPlayer p,BlockPos pos,BlockState state){
 S s=st(p);
 if(c().ticks-s.entered<c().adaptation*20L)return;
 String id=blockId(state);
 if(s.rule==0){
  boolean wood=id.contains("log")||id.contains("leaves")||id.contains("wood");
  if(wood){
   if(c().advantages)effect(p,MobEffects.HASTE,60,0);
  }else if(p.level().getRandom().nextDouble()<.08*intensity(p)){
   effect(p,MobEffects.SLOWNESS,40,0);
   particles(p.level(),ParticleTypes.COMPOSTER,p.getX(),p.getY()+.5,p.getZ(),10,.4);
   p.sendOverlayMessage(Component.literal("The forest roots slow you down!"));
  }
 }
}
public static void leave(UUID id){states.remove(id);}
public static void clear(){states.clear();}
public static List<String> hud(ServerPlayer p){
 S s=st(p);if(s.rule<0)update(p);
 List<String> out=new ArrayList<>();
 if(c().showBiome)out.add("Biome: "+s.biome);
 long left=c().adaptation*20L-(c().ticks-s.entered);
 if(left>0)out.add("New rule in "+time(left));
 out.add(Logic.RULES[Math.max(0,s.rule)]);
 if(c().advantages)out.add("Benefit: "+Logic.BENEFITS[Math.max(0,s.rule)]);
 return out;
}

public static void serverTick(MinecraftServer s){}
public static boolean allowDamage(LivingEntity e,DamageSource source,float amount){return true;}
public static void damaged(LivingEntity e,DamageSource source,float amount){}
public static void kill(ServerPlayer p,LivingEntity killed){}
public static void death(LivingEntity e,DamageSource source){}
public static void inactive(ServerPlayer p){}
public static void stop(){clear();}

}
