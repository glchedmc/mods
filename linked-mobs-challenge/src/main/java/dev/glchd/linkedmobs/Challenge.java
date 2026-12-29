package dev.glchd.linkedmobs;
import dev.glchd.linkedmobs.core.*;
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
import static dev.glchd.linkedmobs.ChallengeMod.*;

public final class Challenge {

static final List<List<Mob>> chains=new ArrayList<>();
static boolean sharing=false;
static List<Mob> chainOf(LivingEntity e){
 for(List<Mob> ch:chains)if(ch.contains(e))return ch;
 return null;
}
public static void tick(ServerPlayer p,PlayerTrack t){
 if(c().ticks%40!=0)return;
 List<Mob> nearby=mobs(p.level(),p.position(),24);
 for(Mob m:nearby){
  if(chainOf(m)!=null)continue;
  List<Mob> candidates=new ArrayList<>();
  for(Mob o:nearby)if(o!=m&&chainOf(o)==null&&o.distanceTo(m)<=c().linkRange)candidates.add(o);
  if(candidates.isEmpty())continue;
  candidates.sort(Comparator.comparingDouble(o->o.distanceToSqr(m)));
  List<Mob> ch=new ArrayList<>();ch.add(m);
  for(Mob o:candidates){if(ch.size()>=c().chainSize)break;ch.add(o);}
  chains.add(ch);
 }
}
public static void serverTick(MinecraftServer s){
 for(List<Mob> ch:chains){
  Mob anchor=null;
  for(Mob m:ch)if(m.isAlive()){anchor=m;break;}
  if(anchor==null){ch.clear();continue;}
  final Mob a=anchor;
  ch.removeIf(m->!m.isAlive()||m.level()!=a.level()||(c().breakChains&&m.distanceTo(a)>c().linkRange*1.5));
 }
 chains.removeIf(ch->ch.size()<2);
 if(c().ticks%6==0)for(List<Mob> ch:chains){
  for(int i=1;i<ch.size();i++){
   Mob a=ch.get(i-1),b=ch.get(i);
   if(a.level() instanceof ServerLevel l)
    line(l,a.position().add(0,a.getBbHeight()*.6,0),b.position().add(0,b.getBbHeight()*.6,0),ParticleTypes.ELECTRIC_SPARK);
  }
 }
}
public static void damaged(LivingEntity e,DamageSource source,float amount){
 if(sharing)return;
 List<Mob> ch=chainOf(e);if(ch==null)return;
 sharing=true;
 try{
  for(Mob m:new ArrayList<>(ch)){
   if(m==e||!m.isAlive()||m.level()!=e.level())continue;
   float share=Logic.share(amount,c().sharedDamage,c().intensity);
   if(share>0)hurt(m,share);
  }
 }finally{sharing=false;}
}
public static void death(LivingEntity e,DamageSource source){
 if(!c().enabled)return;
 List<Mob> ch=chainOf(e);if(ch==null)return;
 for(Mob m:ch)if(m!=e&&m.isAlive()){
  effect(m,MobEffects.STRENGTH,c().rageSeconds*20,c().intensity>=200?1:0);
  effect(m,MobEffects.SPEED,c().rageSeconds*20,0);
  if(m.level() instanceof ServerLevel l)particles(l,ParticleTypes.ANGRY_VILLAGER,m.getX(),m.getY()+m.getBbHeight()+.2,m.getZ(),5,.3);
 }
 ch.remove(e);
}
public static void clear(){chains.clear();sharing=false;}
public static List<String> hud(ServerPlayer p){
 int n=0,members=0;
 for(List<Mob> ch:chains)if(!ch.isEmpty()&&ch.get(0).level()==p.level()&&ch.get(0).distanceTo(p)<=32){n++;members+=ch.size();}
 return List.of("Nearby mob chains: "+n+" ("+members+" mobs)","Shared damage: "+c().sharedDamage+"%");
}

public static void breakBlock(ServerPlayer p,BlockPos pos,BlockState state){}
public static boolean allowDamage(LivingEntity e,DamageSource source,float amount){return true;}
public static void kill(ServerPlayer p,LivingEntity killed){}
public static void leave(UUID id){}
public static void inactive(ServerPlayer p){}
public static void stop(){clear();}

}
