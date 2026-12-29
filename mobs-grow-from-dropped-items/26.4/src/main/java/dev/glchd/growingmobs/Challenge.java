package dev.glchd.growingmobs;
import dev.glchd.growingmobs.core.*;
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
import static dev.glchd.growingmobs.ChallengeMod.*;

public final class Challenge {

static final Map<UUID,Long> next=new HashMap<>();
public static void tick(ServerPlayer p,PlayerTrack t){
 if(c().ticks%10!=0)return;
 ServerLevel l=p.level();
 for(Mob m:mobs(l,p.position(),24)){
  String key=m.getUUID().toString();
  if(next.getOrDefault(m.getUUID(),0L)>c().ticks)continue;
  List<String> stored=c().storedItems.get(key);
  if(stored!=null&&stored.size()>=c().maxStacks)continue;
  List<ItemEntity> items=l.getEntitiesOfClass(ItemEntity.class,m.getBoundingBox().inflate(c().radius),
    it->it.isAlive()&&!it.getItem().isEmpty()&&it.getAge()>=10&&it.distanceToSqr(m)<=c().radius*c().radius);
  if(items.isEmpty())continue;
  ItemEntity target=items.get(0);
  String encoded=encode(l,target.getItem());
  if(encoded.isEmpty())continue;
  line(l,target.position(),m.position().add(0,1,0),ParticleTypes.WAX_ON);
  c().storedItems.computeIfAbsent(key,k->new ArrayList<>()).add(encoded);
  target.discard();
  apply(m,c().storedItems.get(key).size(),intensity(p));
  m.heal(2);
  sound(l,m.position(),SoundEvents.SLIME_SQUISH,1.1f);
  next.put(m.getUUID(),c().ticks+c().interval*20L);
 }
}
static void apply(LivingEntity m,int count,double intensity){
 double add=Logic.growth(count,c().growth,intensity);
 float before=m.getMaxHealth();
 modifier(m,Attributes.SCALE,"growth_scale",add,AttributeModifier.Operation.ADD_VALUE);
 modifier(m,Attributes.MAX_HEALTH,"growth_health",add,AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
 modifier(m,Attributes.ATTACK_DAMAGE,"growth_damage",add*.5,AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
 if(m.getMaxHealth()>before)m.heal(m.getMaxHealth()-before);
 m.setCustomName(Component.literal("Grown "+m.getType().getDescription().getString()+" ("+count+")"));
 m.setCustomNameVisible(true);
}
static void clearModifiers(LivingEntity m){
 removeModifier(m,Attributes.SCALE,"growth_scale");
 removeModifier(m,Attributes.MAX_HEALTH,"growth_health");
 removeModifier(m,Attributes.ATTACK_DAMAGE,"growth_damage");
 if(m.isAlive()&&m.getHealth()>m.getMaxHealth())m.setHealth(m.getMaxHealth());
 m.setCustomName(null);m.setCustomNameVisible(false);
}
static String encode(ServerLevel l,ItemStack s){
 return ItemStack.OPTIONAL_CODEC.encodeStart(net.minecraft.resources.RegistryOps.create(com.mojang.serialization.JsonOps.INSTANCE,l.registryAccess()),s)
 .result().map(com.google.gson.JsonElement::toString).orElse("");
}
static ItemStack decode(ServerLevel l,String s){
 try{
  return ItemStack.OPTIONAL_CODEC.parse(net.minecraft.resources.RegistryOps.create(com.mojang.serialization.JsonOps.INSTANCE,l.registryAccess()),
   com.google.gson.JsonParser.parseString(s)).result().orElse(ItemStack.EMPTY);
 }catch(Exception e){return ItemStack.EMPTY;}
}
static void release(LivingEntity m){
 List<String> data=c().storedItems.remove(m.getUUID().toString());
 if(data==null||!(m.level() instanceof ServerLevel l))return;
 for(String s:data){
  ItemStack stack=decode(l,s);
  if(!stack.isEmpty()){
   ItemEntity item=new ItemEntity(l,m.getX(),m.getY()+.5,m.getZ(),stack);
   item.setDefaultPickUpDelay();l.addFreshEntity(item);
  }
 }
 clearModifiers(m);
 particles(l,ParticleTypes.HAPPY_VILLAGER,m.getX(),m.getY()+1,m.getZ(),16,.5);
}
public static void death(LivingEntity e,DamageSource source){
 if(c().storedItems.containsKey(e.getUUID().toString()))release(e);
}
public static void serverTick(MinecraftServer s){
 if(c().ticks%40!=0||c().storedItems.isEmpty())return;
 for(ServerPlayer p:s.getPlayerList().getPlayers()){
  for(Mob m:mobs(p.level(),p.position(),32)){
   List<String> data=c().storedItems.get(m.getUUID().toString());
   if(data!=null)apply(m,data.size(),intensity(p));
  }
 }
}
public static void stop(){
 if(server()!=null&&c().returnOnStop){
  for(ServerLevel l:server().getAllLevels()){
   List<LivingEntity> found=new ArrayList<>();
   for(Entity e:l.getAllEntities())if(e instanceof LivingEntity m&&c().storedItems.containsKey(m.getUUID().toString()))found.add(m);
   for(LivingEntity m:found)release(m);
  }
 }
 next.clear();
}
public static void clear(){next.clear();}
public static List<String> hud(ServerPlayer p){
 int grown=0,stacks=0;
 for(Mob m:mobs(p.level(),p.position(),24)){
  List<String> data=c().storedItems.get(m.getUUID().toString());
  if(data!=null){grown++;stacks+=data.size();}
 }
 return List.of("Nearby grown mobs: "+grown,"Items they are carrying: "+stacks+" stacks");
}

public static void breakBlock(ServerPlayer p,BlockPos pos,BlockState state){}
public static boolean allowDamage(LivingEntity e,DamageSource source,float amount){return true;}
public static void damaged(LivingEntity e,DamageSource source,float amount){}
public static void kill(ServerPlayer p,LivingEntity killed){}
public static void leave(UUID id){}
public static void inactive(ServerPlayer p){}

}
