package com.kingdomunique.mixin;

import com.kingdomunique.entity.CitizenVillager;
import com.kingdomunique.soldier.SoldierOrderManager;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** バニラ村人に国民データを付与する（軽量・既存エンティティ再利用）。 */
@Mixin(VillagerEntity.class)
public abstract class CitizenVillagerMixin implements CitizenVillager {

    @Unique
    private String kingdomUnique$role = "";

    @Unique
    private String kingdomUnique$ownerUuid = "";

    @Unique
    private boolean kingdomUnique$populationLossCounted;

    @Override
    public boolean ku$isPopulationLossCounted() {
        return kingdomUnique$populationLossCounted;
    }

    @Override
    public void ku$setPopulationLossCounted(boolean counted) {
        kingdomUnique$populationLossCounted = counted;
    }

    @Inject(method = "interactMob", at = @At("HEAD"), cancellable = true)
    private void kingdomUnique$preventVanillaTrading(PlayerEntity player, Hand hand,
                                                    CallbackInfoReturnable<ActionResult> cir) {
        if (!kingdomUnique$ownerUuid.isEmpty()) {
            cir.setReturnValue(ActionResult.SUCCESS);
        }
    }

    /** 兵士の武器ロック（Gemini 提示: バニラAIによる消去を防ぐ）。 */
    @Unique
    private ItemStack kingdomUnique$lockedWeapon = ItemStack.EMPTY;

    @Override
    public void ku$setLockedWeapon(ItemStack stack) {
        if (com.kingdomunique.item.unique.awakening.MythicAwakening.isMythicWeapon(stack)) {
            return;
        }
        this.kingdomUnique$lockedWeapon = (stack == null || stack.isEmpty())
                ? ItemStack.EMPTY : stack.copy();
        ((VillagerEntity) (Object) this).equipStack(EquipmentSlot.MAINHAND,
                this.kingdomUnique$lockedWeapon.copy());
    }

    @Override
    public ItemStack ku$getLockedWeapon() {
        return this.kingdomUnique$lockedWeapon;
    }

    /** 毎tick: バニラAIが武器を消したらロック武器を即座に復元する。 */
    @Inject(method = "tick", at = @At("TAIL"))
    private void kingdomUnique$keepSoldierWeapon(CallbackInfo ci) {
        VillagerEntity self = (VillagerEntity) (Object) this;
        if (self.getWorld().isClient() || !CitizenVillager.ROLE_SOLDIER.equals(kingdomUnique$role)) {
            return;
        }
        self.setCanPickUpLoot(false);
        ItemStack stripped = ItemStack.EMPTY;
        if (com.kingdomunique.item.unique.awakening.MythicAwakening.isMythicWeapon(kingdomUnique$lockedWeapon)) {
            stripped = kingdomUnique$lockedWeapon.copy();
            kingdomUnique$lockedWeapon = ItemStack.EMPTY;
        }
        ItemStack current = self.getEquippedStack(EquipmentSlot.MAINHAND);
        if (com.kingdomunique.item.unique.awakening.MythicAwakening.isMythicWeapon(current)) {
            if (stripped.isEmpty()) {
                stripped = current.copy();
            }
            self.equipStack(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            current = ItemStack.EMPTY;
        }
        if (!stripped.isEmpty()) {
            kingdomUnique$returnMythicWeapon(self, stripped);
        }
        if (!kingdomUnique$lockedWeapon.isEmpty()
                && !ItemStack.areItemsAndComponentsEqual(current, kingdomUnique$lockedWeapon)) {
            self.equipStack(EquipmentSlot.MAINHAND, kingdomUnique$lockedWeapon.copy());
        }
    }

    @Unique
    private void kingdomUnique$returnMythicWeapon(VillagerEntity self, ItemStack stack) {
        if (self.getWorld() instanceof net.minecraft.server.world.ServerWorld sw
                && kingdomUnique$ownerUuid != null && !kingdomUnique$ownerUuid.isEmpty()) {
            try {
                java.util.UUID ownerId = java.util.UUID.fromString(kingdomUnique$ownerUuid);
                net.minecraft.server.network.ServerPlayerEntity owner =
                        sw.getServer().getPlayerManager().getPlayer(ownerId);
                if (owner != null) {
                    com.kingdomunique.reward.RewardUtil.deliver(owner, stack);
                    owner.sendMessage(net.minecraft.text.Text.literal(
                            "§6[兵士] 兵士は神話武器を装備できないため、武器を返却しました。"), false);
                    return;
                }
            } catch (IllegalArgumentException ignored) {
                // fall through to drop
            }
        }
        self.dropStack(stack);
    }

    @Override
    public String ku$getRole() {
        return kingdomUnique$role;
    }

    @Override
    public void ku$setRole(String role) {
        kingdomUnique$role = role == null ? "" : role;
    }

    @Override
    public String ku$getOwnerUuid() {
        return kingdomUnique$ownerUuid;
    }

    @Override
    public void ku$setOwnerUuid(String uuid) {
        kingdomUnique$ownerUuid = uuid == null ? "" : uuid;
    }

    @Inject(method = "mobTick", at = @At("TAIL"))
    private void kingdomUnique$waitAtSoldierHoldPosition(CallbackInfo ci) {
        if (CitizenVillager.ROLE_SOLDIER.equals(kingdomUnique$role)) {
            SoldierOrderManager.waitAtHoldPosition((VillagerEntity) (Object) this);
        }
    }

    @Inject(method = "writeCustomDataToNbt", at = @At("HEAD"))
    private void kingdomUnique$writeCitizenData(NbtCompound nbt, CallbackInfo ci) {
        nbt.putString("ku_role", kingdomUnique$role);
        nbt.putString("ku_owner", kingdomUnique$ownerUuid);
        nbt.putBoolean("ku_population_loss_counted", kingdomUnique$populationLossCounted);
        if (!kingdomUnique$lockedWeapon.isEmpty()) {
            VillagerEntity self = (VillagerEntity) (Object) this;
            nbt.put("ku_locked_weapon",
                    kingdomUnique$lockedWeapon.encode(self.getRegistryManager()));
        }
    }

    @Inject(method = "readCustomDataFromNbt", at = @At("HEAD"))
    private void kingdomUnique$readCitizenData(NbtCompound nbt, CallbackInfo ci) {
        kingdomUnique$role = nbt.getString("ku_role");
        kingdomUnique$ownerUuid = nbt.getString("ku_owner");
        kingdomUnique$populationLossCounted = nbt.getBoolean("ku_population_loss_counted");
        if (nbt.contains("ku_locked_weapon", NbtElement.COMPOUND_TYPE)) {
            VillagerEntity self = (VillagerEntity) (Object) this;
            kingdomUnique$lockedWeapon = ItemStack.fromNbt(self.getRegistryManager(),
                    nbt.getCompound("ku_locked_weapon")).orElse(ItemStack.EMPTY);
            if (!kingdomUnique$lockedWeapon.isEmpty()) {
                self.equipStack(EquipmentSlot.MAINHAND, kingdomUnique$lockedWeapon.copy());
            }
        }
    }
}
