package com.player.combattrio;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.ToolMaterial;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class CombatTrioMod implements ModInitializer {
    public static final String MOD_ID = "combattrio";

    public static final Item CLEAVE_SWORD = registerWeapon("cleave_sword",
            new Item.Properties()
                    .sword(ToolMaterial.NETHERITE, 5.0F, -2.2F)
                    .durability(2500)
                    .rarity(Rarity.EPIC)
                    .fireResistant());

    public static final Item SUNDER_AXE = registerWeapon("sunder_axe",
            new Item.Properties()
                    .axe(ToolMaterial.NETHERITE, 7.0F, -2.9F)
                    .durability(2500)
                    .rarity(Rarity.EPIC)
                    .fireResistant());

    public static final Item PIERCER_MACE = registerWeapon("piercer_mace",
            new Item.Properties()
                    .durability(2500)
                    .rarity(Rarity.EPIC)
                    .fireResistant()
                    .attributes(ItemAttributeModifiers.builder()
                            .add(Attributes.ATTACK_DAMAGE,
                                    new AttributeModifier(Item.BASE_ATTACK_DAMAGE_ID, 9.0, AttributeModifier.Operation.ADD_VALUE),
                                    EquipmentSlotGroup.MAINHAND)
                            .add(Attributes.ATTACK_SPEED,
                                    new AttributeModifier(Item.BASE_ATTACK_SPEED_ID, -2.6, AttributeModifier.Operation.ADD_VALUE),
                                    EquipmentSlotGroup.MAINHAND)
                            .add(Attributes.ENTITY_INTERACTION_RANGE,
                                    new AttributeModifier(Identifier.fromNamespaceAndPath(MOD_ID, "piercer_reach"), 2.0, AttributeModifier.Operation.ADD_VALUE),
                                    EquipmentSlotGroup.MAINHAND)
                            .build()));

    private static final Map<UUID, Integer> AXE_COMBO_HITS = new HashMap<>();
    private static final Map<UUID, Long> AXE_LAST_HIT_TIME = new HashMap<>();
    private static final Map<UUID, Long> UPPERCUT_TARGET_UNTIL = new HashMap<>();

    private static Item registerWeapon(String name, Item.Properties properties) {
        Identifier id = Identifier.fromNamespaceAndPath(MOD_ID, name);
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id);
        return Registry.register(BuiltInRegistries.ITEM, key, new Item(properties.setId(key)));
    }
        @Override
    public void onInitialize() {
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(entries -> {
            entries.accept(CLEAVE_SWORD);
            entries.accept(SUNDER_AXE);
            entries.accept(PIERCER_MACE);
        });

        UseItemCallback.EVENT.register((player, level, hand) -> {
            ItemStack stack = player.getItemInHand(hand);
            if (stack.isEmpty()) return InteractionResult.PASS;

            if (stack.is(CLEAVE_SWORD) || stack.is(ItemTags.SWORDS)) {
                if (player.getCooldowns().isOnCooldown(stack)) return InteractionResult.PASS;
                int tier = getSwordTier(stack);
                double dashPower = tier == 4 ? 1.65 : (tier == 3 ? 1.35 : (tier == 2 ? 1.10 : 0.85));
                int cooldownTicks = tier == 4 ? 70 : (tier == 3 ? 90 : (tier == 2 ? 120 : 160));

                Vec3 look = player.getLookAngle();
                player.setDeltaMovement(new Vec3(look.x * dashPower, Math.max(look.y * 0.45, 0.22), look.z * dashPower));
                player.hurtMarked = true;
                player.fallDistance = 0.0F;
                player.getCooldowns().addCooldown(stack, cooldownTicks);

                if (!level.isClientSide() && level instanceof ServerLevel serverLevel) {
                    serverLevel.playSound(null, player.blockPosition(), SoundEvents.BREEZE_JUMP, SoundSource.PLAYERS, 0.9F, 1.3F);
                    serverLevel.sendParticles(ParticleTypes.SWEEP_ATTACK, player.getX(), player.getY() + 1.0, player.getZ(), 2, 0.3, 0.2, 0.3, 0.0);
                }
                return InteractionResult.SUCCESS;
            }

            if (stack.is(PIERCER_MACE)) {
                if (player.getCooldowns().isOnCooldown(stack)) return InteractionResult.PASS;
                if (!level.isClientSide() && level instanceof ServerLevel serverLevel) {
                    Vec3 center = player.getEyePosition().add(player.getLookAngle().scale(2.8));
                    List<LivingEntity> targets = serverLevel.getEntitiesOfClass(LivingEntity.class, new AABB(center, center).inflate(2.2),
                            e -> e != player && e.isAlive() && !isBoss(e));
                    if (!targets.isEmpty()) {
                        for (LivingEntity target : targets) {
                            target.hurtServer(serverLevel, player.damageSources().playerAttack(player), 6.0F);
                            target.setDeltaMovement(target.getDeltaMovement().x * 0.3, 1.05, target.getDeltaMovement().z * 0.3);
                            target.hurtMarked = true;
                            UPPERCUT_TARGET_UNTIL.put(target.getUUID(), serverLevel.getGameTime() + 60L);
                        }
                        player.getCooldowns().addCooldown(stack, 120);
                        serverLevel.playSound(null, player.blockPosition(), SoundEvents.MACE_SMASH_AIR, SoundSource.PLAYERS, 1.0F, 1.4F);
                        serverLevel.sendParticles(ParticleTypes.GUST, center.x, center.y, center.z, 3, 0.4, 0.4, 0.4, 0.0);
                    }
                }
                return InteractionResult.SUCCESS;
            }
            return InteractionResult.PASS;
        });

        AttackEntityCallback.EVENT.register((player, level, hand, entity, hitResult) -> {
            if (level.isClientSide() || !(level instanceof ServerLevel serverLevel) || !(entity instanceof LivingEntity target)) return InteractionResult.PASS;
            ItemStack stack = player.getMainHandItem();
            if (stack.isEmpty()) return InteractionResult.PASS;

            if (stack.is(CLEAVE_SWORD) || stack.is(ItemTags.SWORDS)) {
                int tier = getSwordTier(stack);
                float chance = tier == 4 ? 0.50F : (tier == 3 ? 0.40F : (tier == 2 ? 0.25F : 0.15F));
                if (player.getRandom().nextFloat() < chance) {
                    target.addEffect(new MobEffectInstance(MobEffects.WITHER, tier >= 3 ? 80 : (tier == 2 ? 60 : 40), tier == 4 ? 1 : 0));
                    serverLevel.sendParticles(ParticleTypes.DAMAGE_INDICATOR, target.getX(), target.getY() + 1.0, target.getZ(), 5, 0.25, 0.3, 0.25, 0.05);
                }
            }

            if (stack.is(SUNDER_AXE) || stack.is(ItemTags.AXES)) {
                UUID pid = player.getUUID();
                long now = serverLevel.getGameTime();
                int hits = (now - AXE_LAST_HIT_TIME.getOrDefault(pid, 0L) > 160L) ? 1 : AXE_COMBO_HITS.getOrDefault(pid, 0) + 1;
                AXE_LAST_HIT_TIME.put(pid, now);

                if (hits < 4) {
                    AXE_COMBO_HITS.put(pid, hits);
                    if (hits == 3) {
                        serverLevel.playSound(null, player.blockPosition(), SoundEvents.ANVIL_PLACE, SoundSource.PLAYERS, 0.6F, 1.7F);
                        serverLevel.sendParticles(ParticleTypes.CRIT, target.getX(), target.getY() + 1.0, target.getZ(), 8, 0.3, 0.3, 0.3, 0.1);
                    }
                } else {
                    AXE_COMBO_HITS.put(pid, 0);
                    int tier = getAxeTier(stack);
                    float bonus = tier == 4 ? 7.5F : (tier == 3 ? 4.5F : (tier == 2 ? 3.0F : 1.5F));
                    int armorDmg = tier == 4 ? 30 : (tier == 3 ? 20 : (tier == 2 ? 12 : 5));
                    int shieldCd = tier == 4 ? 200 : (tier == 3 ? 180 : (tier == 2 ? 150 : 120));

                    target.hurtServer(serverLevel, player.damageSources().playerAttack(player), bonus);
                    for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
                        ItemStack armor = target.getItemBySlot(slot);
                        if (!armor.isEmpty() && armor.isDamageableItem()) armor.hurtAndBreak(armorDmg, target, slot);
                    }
                    if (target instanceof Player tp && tp.isBlocking()) {
                        ItemStack shield = tp.getUseItem();
                        tp.stopUsingItem();
                        tp.getCooldowns().addCooldown(shield, shieldCd);
                        serverLevel.playSound(null, tp.blockPosition(), SoundEvents.SHIELD_BREAK.value(), SoundSource.PLAYERS, 1.0F, 0.9F);
                    }
                    serverLevel.playSound(null, target.blockPosition(), SoundEvents.MACE_SMASH_GROUND_HEAVY, SoundSource.PLAYERS, 0.9F, 1.1F);
                    serverLevel.sendParticles(ParticleTypes.ENCHANTED_HIT, target.getX(), target.getY() + 1.0, target.getZ(), 18, 0.4, 0.4, 0.4, 0.15);
                }
            }

            if (stack.is(PIERCER_MACE)) {
                Long airUntil = UPPERCUT_TARGET_UNTIL.get(target.getUUID());
                if (airUntil != null && serverLevel.getGameTime() <= airUntil && !target.onGround()) {
                    UPPERCUT_TARGET_UNTIL.remove(target.getUUID());
                    target.hurtServer(serverLevel, player.damageSources().playerAttack(player), 5.0F);
                    serverLevel.playSound(null, target.blockPosition(), SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 1.0F, 1.3F);
                    serverLevel.sendParticles(ParticleTypes.CRIT, target.getX(), target.getY() + 1.0, target.getZ(), 16, 0.35, 0.35, 0.35, 0.2);
                }
            }
            return InteractionResult.PASS;
        });
    }

    private static int getSwordTier(ItemStack s) {
        return s.is(CLEAVE_SWORD) ? 4 : (s.is(Items.NETHERITE_SWORD) || s.is(Items.DIAMOND_SWORD) ? 3 : (s.is(Items.IRON_SWORD) ? 2 : 1));
    }

    private static int getAxeTier(ItemStack s) {
        return s.is(SUNDER_AXE) ? 4 : (s.is(Items.NETHERITE_AXE) || s.is(Items.DIAMOND_AXE) ? 3 : (s.is(Items.IRON_AXE) ? 2 : 1));
    }

    private static boolean isBoss(LivingEntity e) {
        return e instanceof EnderDragon || e instanceof WitherBoss || e instanceof Warden;
    }
}
