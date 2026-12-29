package dev.glchd.copyingmobs;
import dev.glchd.copyingmobs.core.*;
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
import static dev.glchd.copyingmobs.ChallengeMod.*;

public final class Challenge {

static final class S{long jump,sprint,eat,mine;String last="None";}
static final Map<UUID,S> states=new HashMap<>();
static S st(ServerPlayer p){return states.computeIfAbsent(p.getUUID(),k->new S());}
static void copied(ServerPlayer p,String action,List<Mob> mobs){
 st(p).last=action+" ("+mobs.size()+")";
 for(Mob m:mobs)particles(p.level(),ParticleTypes.ENCHANT,m.getX(),m.getY()+m.getBbHeight()+.2,m.getZ(),8,.3);
}
static boolean hidden(ServerPlayer p){return c().sneakHides&&p.isShiftKeyDown();}
public static void tick(ServerPlayer p,PlayerTrack t){
 S s=st(p);long now=c().ticks;
 boolean ate=p.getFoodData().getFoodLevel()>t.food;
 if(hidden(p))return;
 if(!t.jumped&&!ate&&(!p.isSprinting()||now<s.sprint))return;
 List<Mob> mobs=mobs(p.level(),p.position(),c().radius);
 if(mobs.isEmpty())return;
 int dur=c().effectSeconds*20;
 int amp=Logic.amp(intensity(p));
 if(c().copyJump&&t.jumped&&now>=s.jump){
  s.jump=now+10;
  for(Mob m:mobs)if(m.onGround())launch(m,new Vec3(m.getDeltaMovement().x,.42+.08*amp,m.getDeltaMovement().z));
  copied(p,"Jumping",mobs);
 }
 if(c().copySprint&&p.isSprinting()&&now>=s.sprint){
  s.sprint=now+20;
  for(Mob m:mobs)effect(m,MobEffects.SPEED,dur,amp);
  copied(p,"Sprinting",mobs);
 }
 if(c().copyEating&&ate){
  for(Mob m:mobs){
   m.heal((float)(3*intensity(p)));
   particles(p.level(),ParticleTypes.HEART,m.getX(),m.getY()+m.getBbHeight(),m.getZ(),3,.3);
  }
  copied(p,"Eating",mobs);
 }
}
public static void breakBlock(ServerPlayer p,BlockPos pos,BlockState state){
 if(!c().copyMining||hidden(p))return;
 S s=st(p);if(c().ticks<s.mine)return;
 List<Mob> mobs=mobs(p.level(),p.position(),c().radius);
 if(mobs.isEmpty())return;
 s.mine=c().ticks+20;
 for(Mob m:mobs){
  effect(m,MobEffects.STRENGTH,c().effectSeconds*20,Logic.amp(intensity(p)));
 }
 copied(p,"Mining",mobs);
}
public static void leave(UUID id){states.remove(id);}
public static void clear(){states.clear();}
public static List<String> hud(ServerPlayer p){
 int n=mobs(p.level(),p.position(),c().radius).size();
 return List.of("Mobs watching: "+n,"Last copied: "+st(p).last,hidden(p)?"Hidden: mobs are not copying":"Sneak to stop them copying");
}

public static void serverTick(MinecraftServer s){}
public static boolean allowDamage(LivingEntity e,DamageSource source,float amount){return true;}
public static void damaged(LivingEntity e,DamageSource source,float amount){}
public static void kill(ServerPlayer p,LivingEntity killed){}
public static void death(LivingEntity e,DamageSource source){}
public static void inactive(ServerPlayer p){}
public static void stop(){clear();}

}
