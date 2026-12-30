package dev.glchd.blockdebt;
import dev.glchd.blockdebt.core.*;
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
import static dev.glchd.blockdebt.ChallengeMod.*;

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

record Pending(ServerPlayer p,ServerLevel l,net.minecraft.world.InteractionHand hand,Item item,Block block,int count,List<BlockPos> pos,List<BlockState> before){}
static final List<Pending> pending=new ArrayList<>();
static final Map<UUID,Long> nextShake=new HashMap<>();
static int debt(ServerPlayer p){return c().savedData.getOrDefault(p.getUUID().toString(),0);}
static void setDebt(ServerPlayer p,int value){
 if(value<=0)c().savedData.remove(p.getUUID().toString());
 else c().savedData.put(p.getUUID().toString(),Math.min(100000,value));
}
static int limit(ServerPlayer p){return Logic.limit(c().debtLimit,intensity(p));}
static boolean plant(BlockState b){
 String id=blockId(b);
 return id.equals("minecraft:short_grass")||id.equals("minecraft:tall_grass")||id.equals("minecraft:fern")
  ||id.equals("minecraft:large_fern")||id.equals("minecraft:dead_bush")||id.equals("minecraft:wheat")
  ||id.equals("minecraft:carrots")||id.equals("minecraft:potatoes")||id.equals("minecraft:beetroots")
  ||id.equals("minecraft:nether_wart")||id.equals("minecraft:snow")||id.equals("minecraft:torch")
  ||id.equals("minecraft:wall_torch")||b.getBlock() instanceof FlowerBlock||b.getBlock() instanceof TallFlowerBlock;
}
public static void breakBlock(ServerPlayer p,BlockPos pos,BlockState state){
 if(c().ignorePlants&&plant(state))return;
 int add=c().oreDebt&&blockId(state).endsWith("_ore")?2:1;
 int before=debt(p);setDebt(p,before+add);
 if(before<limit(p)&&debt(p)>=limit(p)){
  nextShake.put(p.getUUID(),c().ticks+40);
  overlay(p,"Block debt limit reached! Place blocks to calm the ground.");
  sound(p.level(),p.position(),SoundEvents.WARDEN_HEARTBEAT,.8f);
 }
 Vec3 v=Vec3.atCenterOf(pos);
 particles(p.level(),dust(debt(p)>=limit(p)?c().dangerColor:c().effectColor),v.x,v.y,v.z,5,.25);
}
public static void serverTick(MinecraftServer server){
 Set<String> counted=new HashSet<>();
 for(Pending q:pending){
  ServerPlayer p=q.p;if(!active(p)||p.level()!=q.l)continue;
  ItemStack after=p.getItemInHand(q.hand);
  boolean consumed=after.isEmpty()||after.getItem()!=q.item||after.getCount()<q.count;
  if(!consumed&&!p.isCreative())continue;
  for(int i=0;i<q.pos.size();i++){
   BlockPos pos=q.pos.get(i);BlockState old=q.before.get(i);
   if(old==null||!q.l.isLoaded(pos))continue;
   BlockState now=q.l.getBlockState(pos);
   if(now==old||now.isAir())continue;
   String key=dimOf(q.l)+":"+pos.asLong();
   boolean matches=now.getBlock()==q.block||now.getBlock().asItem()==q.item;
   if(!matches||!(old.canBeReplaced()||old.isAir()))continue;
   if(!counted.add(key))break;
   int before=debt(p);setDebt(p,before-c().repayEach);
   Vec3 v=Vec3.atCenterOf(pos).add(0,.55,0);
   particles(q.l,dust(c().repayColor),v.x,v.y,v.z,10,.3);
   if(before>=limit(p)&&debt(p)<limit(p)){
    overlay(p,"Block debt reduced. The ground is calm again.");
    sound(q.l,p.position(),SoundEvents.AMETHYST_BLOCK_CHIME,1.3f);
    nextShake.remove(p.getUUID());
   }else if(before>0&&debt(p)==0){
    ring(q.l,p.position(),1.4,dust(c().repayColor));
    overlay(p,"Block debt fully repaid!");
   }
   break;
  }
 }
 pending.clear();
}
public static void tick(ServerPlayer p,PlayerTrack t){
 ServerLevel l=p.level();int d=debt(p),lim=limit(p);long now=c().ticks;
 if(d<lim){nextShake.remove(p.getUUID());return;}
 long next=nextShake.computeIfAbsent(p.getUUID(),k->now+40);
 if(now%10==0){
  ring(l,p.position(),1.2+(now/10%3)*.6,dust(c().dangerColor));
  particles(l,ParticleTypes.CAMPFIRE_COSY_SMOKE,p.getX(),p.getY()+.1,p.getZ(),1,.6);
 }
 if(now<next)return;
 nextShake.put(p.getUUID(),now+c().shakeSeconds*20L);
 double over=Math.min(2,1+(d-lim)/(double)Math.max(1,lim));
 if(p.onGround()||p.isInWater()){
  double angle=now*.73;
  launch(p,new Vec3(Math.cos(angle)*.22*over,.32+.1*over,Math.sin(angle)*.22*over));
 }
 effect(p,MobEffects.SLOWNESS,40,0);
 effect(p,MobEffects.NAUSEA,60,0);
 if(c().shakeDamage>0)hurt(p,(float)Math.min(12,c().shakeDamage*over));
 for(int i=1;i<=3;i++)ring(l,p.position(),i*1.5,dust(c().dangerColor));
 sound(l,p.position(),SoundEvents.GENERIC_EXPLODE.value(),.6f);
 for(Mob m:mobs(l,p.position(),6)){
  if(boss(m)||!m.onGround())continue;
  Vec3 h=flat(p.position(),m.position());
  launch(m,new Vec3(h.x*.45,.4,h.z*.45));
 }
 overlay(p,"The ground is shaking! You still owe "+d+" blocks.");
}
public static void kill(ServerPlayer p,LivingEntity killed){
 if(c().killReduction&&killed instanceof Enemy)setDebt(p,debt(p)-2);
}
public static void leave(UUID id){nextShake.remove(id);pending.removeIf(q->q.p.getUUID().equals(id));}
public static void inactive(ServerPlayer p){leave(p.getUUID());}
public static void clear(){pending.clear();nextShake.clear();}
public static void reset(){clear();c().savedData.clear();}
public static List<String> hud(ServerPlayer p){
 int d=debt(p),lim=limit(p);
 String second="Break blocks to add debt; place blocks to repay";
 if(d>=lim)second="GROUND SHAKE in "+time(nextShake.getOrDefault(p.getUUID(),c().ticks)-c().ticks);
 else if(d>=lim*.75)second="Almost overdue - place some blocks";
 return List.of("Block debt "+d+" / "+lim+" "+bar(d,lim),second);
}

public static void init(){

 net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.register((player,level,hand,hit)->{
  if(player instanceof ServerPlayer p&&!level.isClientSide()&&active(p)){
   ItemStack stack=p.getItemInHand(hand);
   if(!stack.isEmpty()&&stack.getItem() instanceof BlockItem bi){
    ServerLevel l=p.level();
    List<BlockPos> pos=List.of(hit.getBlockPos().immutable(),hit.getBlockPos().relative(hit.getDirection()).immutable());
    List<BlockState> before=new ArrayList<>();
    for(BlockPos q:pos)before.add(l.isLoaded(q)?l.getBlockState(q):null);
    pending.add(new Pending(p,l,hand,stack.getItem(),bi.getBlock(),stack.getCount(),pos,before));
   }
  }
  return net.minecraft.world.InteractionResult.PASS;
 });

}

public static boolean allowDamage(LivingEntity e,DamageSource source,float amount){return true;}
public static void damaged(LivingEntity e,DamageSource source,float amount){}
public static void death(LivingEntity e,DamageSource source){}
public static void stop(){clear();}

}
