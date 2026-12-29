package dev.glchd.groundprotection;
import dev.glchd.groundprotection.core.Config.Saved;
import dev.glchd.groundprotection.core.*;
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
import static dev.glchd.groundprotection.ChallengeMod.*;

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

static final String[] NAMES={"Green","Brown","Gray","Red","Blue","White / Yellow","Dark"};
static final String[] GROUPS={"Creepers and slimes","Zombies and undead","Skeletons and ranged mobs","Nether and fire mobs","End and aquatic mobs","Spiders and arthropods","Illagers, witches and other mobs"};
static final int[] COLORS={0x55C85A,0xA87545,0x9A9A9A,0xD94B3D,0x448DE0,0xE8E2B0,0x383344};
static final class S{int current=-1,mined;boolean protectedNow;long lastBlocked;}
static final Map<UUID,S> states=new HashMap<>();
static S st(ServerPlayer p){
 S s=states.get(p.getUUID());
 if(s==null){
  s=new S();
  String key=p.getUUID().toString();
  Saved d=c().savedData.computeIfAbsent(key,k->new Saved());
  s.current=Math.floorMod(d.current,Logic.count(c().cycle));s.mined=Math.max(0,d.mined);
  states.put(p.getUUID(),s);
 }
 return s;
}
static void store(ServerPlayer p,S s){
 Saved d=c().savedData.computeIfAbsent(p.getUUID().toString(),k->new Saved());
 d.current=s.current;d.mined=s.mined;
}
static int ground(ServerPlayer p){
 ServerLevel l=p.level();BlockPos pos=p.getOnPos();
 if(!l.isLoaded(pos))return -1;
 BlockState b=l.getBlockState(pos);
 if(b.isAir()){pos=p.blockPosition().below();b=l.getBlockState(pos);}
 if(b.isAir())return -1;
 return Logic.family(b.getMapColor(l,pos).col);
}
static boolean isProtected(ServerPlayer p){
 S s=st(p);return p.onGround()&&ground(p)==s.current;
}
public static void breakBlock(ServerPlayer p,BlockPos pos,BlockState state){
 S s=st(p);s.mined++;
 if(s.mined>=c().blocksPerChange){
  s.mined=0;s.current=Logic.next(s.current,c().cycle);
  Vec3 v=Vec3.atCenterOf(pos);
  particles(p.level(),dust(COLORS[s.current]),v.x,v.y,v.z,24,.5);
  ring(p.level(),p.position(),1.4,dust(COLORS[s.current]));
  sound(p.level(),p.position(),SoundEvents.AMETHYST_BLOCK_CHIME,1.2f);
  overlay(p,"Protective color changed to "+NAMES[s.current]+" - protects against "+GROUPS[s.current]);
 }
 store(p,s);
}
public static void tick(ServerPlayer p,PlayerTrack t){
 S s=st(p);
 if(s.current>=Logic.count(c().cycle)){s.current=0;store(p,s);}
 boolean now=isProtected(p);s.protectedNow=now;
 if(c().ticks%10==0){
  if(now)ring(p.level(),p.position(),.85,dust(COLORS[s.current]));
  else particles(p.level(),dust(COLORS[s.current]),p.getX(),p.getY()+.15,p.getZ(),3,.35);
 }
}
static boolean bypass;
// Adjust damage directly by reducing the original amount is handled in allowDamage below.
public static boolean allowDamage(LivingEntity e,DamageSource source,float amount){
 if(bypass||!(e instanceof ServerPlayer p)||!active(p)||amount<=0)return true;
 Entity attacker=source.getEntity();
 if(!(attacker instanceof Enemy))return true;
 if(source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY))return true;
 S s=st(p);
 boolean matches=isProtected(p)&&Logic.group(entityId(attacker),c().cycle)==s.current;
 double factor=matches?1-c().protection/100.0:
   (!isProtected(p)?1+Math.min(.8,c().unprotected/100.0*intensity(p)):1);
 if(Math.abs(factor-1)<.001)return true;
 if(matches){
  ring(p.level(),p.position(),1.1,dust(COLORS[s.current]));
  particles(p.level(),dust(COLORS[s.current]),p.getX(),p.getY()+1,p.getZ(),12,.4);
  if(c().ticks-s.lastBlocked>10){sound(p.level(),p.position(),SoundEvents.AMETHYST_BLOCK_CHIME,1.8f);s.lastBlocked=c().ticks;}
 }
 bypass=true;
 try{p.hurtServer(p.level(),source,(float)(amount*factor));}
 finally{bypass=false;}
 return false;
}
public static void leave(UUID id){states.remove(id);}
public static void inactive(ServerPlayer p){states.remove(p.getUUID());}
public static void clear(){states.clear();}
public static void reset(){clear();c().savedData.clear();}
public static List<String> hud(ServerPlayer p){
 S s=st(p);int g=ground(p);
 List<String> out=new ArrayList<>();
 out.add("Protective color: "+NAMES[s.current]+(isProtected(p)?" - ACTIVE":" - find this ground"));
 out.add("Protects against: "+GROUPS[s.current]);
 out.add("Ground under you: "+(g<0?"none":NAMES[g]));
 out.add("Changes in "+Math.max(1,c().blocksPerChange-s.mined)+" blocks"+
   (c().warnNext?" -> "+NAMES[Logic.next(s.current,c().cycle)]:""));
 return out;
}

public static void init(){

}

public static void serverTick(MinecraftServer s){}
public static void damaged(LivingEntity e,DamageSource source,float amount){}
public static void kill(ServerPlayer p,LivingEntity killed){}
public static void death(LivingEntity e,DamageSource source){}
public static void stop(){clear();}

}
