package dev.glchd.itemweight;
import dev.glchd.itemweight.core.*;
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
import static dev.glchd.itemweight.ChallengeMod.*;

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

static final class S{int current,desired,wasMode=99;long since;boolean air;double peak;}
static final Map<UUID,S> states=new HashMap<>();
static S st(ServerPlayer p){return states.computeIfAbsent(p.getUUID(),k->new S());}
static String itemId(ItemStack s){return s.isEmpty()?"":BuiltInRegistries.ITEM.getKey(s.getItem()).toString();}
static int desired(ServerPlayer p){
 int w=Logic.weight(itemId(p.getMainHandItem()));
 if(c().includeArmor){
  int armor=0;
  for(EquipmentSlot slot:List.of(EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET)){
   int a=Logic.weight(itemId(p.getItemBySlot(slot)));
   if(a>0)armor+=a;
  }
  if(armor>=8)w=Math.min(3,w+1);
 }
 return w;
}
static int color(int w){return w>0?c().heavyColor:w<0?c().effectColor:0xDDDDDD;}
public static void tick(ServerPlayer p,PlayerTrack t){
 S s=st(p);ServerLevel l=p.level();long now=c().ticks;
 int d=desired(p);
 if(d!=s.desired){s.desired=d;s.since=now;}
 if(s.current!=d&&now-s.since>=Math.round(c().switchWarning*20)){
  s.current=d;
  ring(l,p.position(),1.1,dust(color(d)));
  sound(l,p.position(),d>0?SoundEvents.ANVIL_LAND:SoundEvents.AMETHYST_BLOCK_CHIME,d>0?1.6f:1.5f);
 }
 apply(p,s);
 if(now%10==0&&s.current!=0)particles(l,dust(color(s.current)),p.getX(),p.getY()+(s.current>0?.15:1),p.getZ(),3,.3);
 if(p.isInWater()||p.isInLava()||p.isPassenger()||p.isFallFlying()||p.getAbilities().flying){s.air=false;return;}
 if(!p.onGround()){
  if(!s.air){s.air=true;s.peak=t.pos!=null?t.pos.y:p.getY();}
  s.peak=Math.max(s.peak,p.getY());
 }else if(s.air){
  s.air=false;
  double fall=s.peak-p.getY();
  if(s.current>0&&fall>=.8&&fall<40){
   double r=Math.min(12,c().slamRadius*Math.sqrt(intensity(p))*(.75+s.current*.15));
   for(Mob m:mobs(l,p.position(),r)){
    if(boss(m))continue;
    Vec3 h=flat(p.position(),m.position());
    launch(m,new Vec3(h.x*.7,.32,h.z*.7));
    hurt(m,(float)Math.min(8,s.current*.75+Math.min(3,fall*.25)));
   }
   ring(l,p.position(),r*.5,dust(c().heavyColor));ring(l,p.position(),r,dust(c().heavyColor));
   sound(l,p.position(),SoundEvents.MACE_SMASH_GROUND,1f);
  }
 }
}
static void apply(ServerPlayer p,S s){
 int w=s.current;double power=intensity(p);
 double speed=w>0?-Logic.penalty(c().heavySlow,w,power):w<0?c().lightBoost/100.0:0;
 modifier(p,Attributes.MOVEMENT_SPEED,"weight_speed",speed,AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
 modifier(p,Attributes.GRAVITY,"weight_gravity",w>0?Math.min(.8,.15*w*power):w<0?-.4:0,AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
 modifier(p,Attributes.JUMP_STRENGTH,"weight_jump",w>0?-Math.min(.45,.08*w*power):w<0?.18:0,AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
 modifier(p,Attributes.KNOCKBACK_RESISTANCE,"weight_knockback",w>0?Math.min(1,.25*w):0,AttributeModifier.Operation.ADD_VALUE);
 modifier(p,Attributes.FALL_DAMAGE_MULTIPLIER,"weight_fall",w>0&&c().heavyFall?Math.min(1.5,.2*w*power):w<0&&c().lightFall?-.5:0,AttributeModifier.Operation.ADD_VALUE);
}
static void release(ServerPlayer p){
 if(p==null)return;
 removeModifier(p,Attributes.MOVEMENT_SPEED,"weight_speed");
 removeModifier(p,Attributes.GRAVITY,"weight_gravity");
 removeModifier(p,Attributes.JUMP_STRENGTH,"weight_jump");
 removeModifier(p,Attributes.KNOCKBACK_RESISTANCE,"weight_knockback");
 removeModifier(p,Attributes.FALL_DAMAGE_MULTIPLIER,"weight_fall");
 states.remove(p.getUUID());
}
public static void leave(UUID id){
 ServerPlayer p=server()==null?null:server().getPlayerList().getPlayer(id);
 // Dimension changes and respawns replace the player entity; release carried modifiers.
 if(p!=null&&server()!=null){
  PlayerTrack t=track(p);
  if(t.entity!=null&&t.entity!=p)release(t.entity);
 }
 release(p);states.remove(id);
}
public static void inactive(ServerPlayer p){release(p);}
public static void stop(){
 if(server()!=null)for(ServerPlayer p:server().getPlayerList().getPlayers())release(p);
 clear();
}
public static void clear(){states.clear();}
public static List<String> hud(ServerPlayer p){
 S s=st(p);
 String mode=s.current>0?"Heavy ("+s.current+"/3)":s.current<0?"Light":"Normal";
 String detail=s.current>0?"Slow movement, but landings create shockwaves":s.current<0?"Fast movement, higher jumps and softer falls":"Hold a heavy or light item to change your weight";
 if(s.current!=s.desired)detail="Weight changing to "+(s.desired>0?"heavy":s.desired<0?"light":"normal");
 return List.of("Selected item weight: "+mode,detail);
}

public static void init(){

}

public static void serverTick(MinecraftServer s){}
public static void breakBlock(ServerPlayer p,BlockPos pos,BlockState state){}
public static boolean allowDamage(LivingEntity e,DamageSource source,float amount){return true;}
public static void damaged(LivingEntity e,DamageSource source,float amount){}
public static void kill(ServerPlayer p,LivingEntity killed){}
public static void death(LivingEntity e,DamageSource source){}

public static void reset(){clear();}
}
