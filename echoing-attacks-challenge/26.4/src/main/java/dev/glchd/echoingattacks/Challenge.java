package dev.glchd.echoingattacks;
import dev.glchd.echoingattacks.core.*;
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
import static dev.glchd.echoingattacks.ChallengeMod.*;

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

static final class Echo{UUID owner;ServerLevel level;Vec3 pos;long start,end;float damage;boolean done;}
static final List<Echo> echoes=new ArrayList<>();
static boolean echoing;
public static void damaged(LivingEntity e,DamageSource source,float amount){
 if(echoing||!c().enabled||amount<=0)return;
 if(!(source.getEntity() instanceof ServerPlayer p)||!active(p)||e==p||e instanceof ServerPlayer)return;
 if(!(e instanceof Mob))return;
 boolean direct=source.getDirectEntity()==p;
 if(!direct&&!(c().projectiles&&source.getDirectEntity() instanceof net.minecraft.world.entity.projectile.Projectile))return;
 ServerLevel l=p.level();if(e.level()!=l)return;
 int count=0;for(Echo x:echoes)if(x.owner.equals(p.getUUID()))count++;
 int repeats=c().echoes+1;
 long delay=Logic.delay(c().delay,intensity(p));
 for(int i=1;i<=repeats;i++){
  if(count>=c().maxEchoes)break;
  Echo x=new Echo();x.owner=p.getUUID();x.level=l;x.pos=e.position();x.start=c().ticks;x.end=c().ticks+delay*i;
  x.damage=Logic.damage(amount,c().damagePercent,i);echoes.add(x);count++;
 }
 sound(l,e.position(),SoundEvents.AMETHYST_BLOCK_CHIME,1.6f);
}
public static void serverTick(MinecraftServer server){
 long now=c().ticks;
 List<Echo> ready=new ArrayList<>();
 Iterator<Echo> it=echoes.iterator();
 while(it.hasNext()){
  Echo x=it.next();ServerPlayer p=server.getPlayerList().getPlayer(x.owner);
  if(p==null||!active(p)||p.level()!=x.level){it.remove();continue;}
  if(now>=x.end){ready.add(x);it.remove();continue;}
  if((now-x.start)%5==0){
   long left=x.end-now;
   int col=left<=15?c().warningColor:c().effectColor;
   ring(x.level,x.pos,c().radius,dust(col));
   double f=Math.max(0,Math.min(1,(double)left/(x.end-x.start)));
   if(f<.95)ring(x.level,x.pos,.25+(c().radius-.25)*f,dust(col));
  }
 }
 for(Echo x:ready)strike(server.getPlayerList().getPlayer(x.owner),x);
}
static void strike(ServerPlayer p,Echo x){
 if(p==null)return;
 ServerLevel l=x.level;double r=c().radius;
 echoing=true;
 try{
  AABB box=new AABB(x.pos.x-r,x.pos.y-1,x.pos.z-r,x.pos.x+r,x.pos.y+2.5,x.pos.z+r);
  for(LivingEntity e:l.getEntitiesOfClass(LivingEntity.class,box,e->e.isAlive()&&!e.isSpectator())){
   double dx=e.getX()-x.pos.x,dz=e.getZ()-x.pos.z;
   if(dx*dx+dz*dz>r*r)continue;
   if(e instanceof ServerPlayer other){
    if(other!=p||!c().hurtPlayer||!active(other))continue;
    hurt(other,Math.max(.5f,x.damage*.5f));
   }else if(e instanceof Mob&&(e instanceof Enemy)){
    e.hurtServer(l,l.damageSources().playerAttack(p),x.damage);
   }
  }
  ring(l,x.pos,r,dust(c().warningColor));
  particles(l,ParticleTypes.SWEEP_ATTACK,x.pos.x,x.pos.y+1,x.pos.z,3,.35);
  sound(l,x.pos,SoundEvents.PLAYER_ATTACK_SWEEP,.7f);
 }finally{echoing=false;}
}
public static void leave(UUID id){echoes.removeIf(x->x.owner.equals(id));}
public static void inactive(ServerPlayer p){leave(p.getUUID());}
public static void clear(){echoes.clear();echoing=false;}
public static List<String> hud(ServerPlayer p){
 int n=0;long next=Long.MAX_VALUE;
 for(Echo x:echoes)if(x.owner.equals(p.getUUID())){n++;next=Math.min(next,x.end-c().ticks);}
 return List.of("Pending attack echoes: "+n,n>0?"Next echo in "+fmt(Math.max(0,next)/20.0)+"s - leave the marked area":"Your attacks will repeat where they land");
}

public static void init(){

}

public static void tick(ServerPlayer p,ChallengeMod.PlayerTrack t){}
public static void breakBlock(ServerPlayer p,BlockPos pos,BlockState state){}
public static boolean allowDamage(LivingEntity e,DamageSource source,float amount){return true;}
public static void kill(ServerPlayer p,LivingEntity killed){}
public static void death(LivingEntity e,DamageSource source){}
public static void stop(){clear();}

public static void reset(){clear();}
}
