/*
 * Waterflasks, Copyright (C) 2022 Gaelmare
 * Licensed under v3 of the GPL. You may obtain a copy of the license at:
 * https://github.com/Gaelmare/WaterFlasks/blob/1.18/LICENSE
 */

package org.labellum.mc.waterflasks.item;

import net.dries007.tfc.client.RenderHelpers;
import net.dries007.tfc.common.TFCTags;
import net.dries007.tfc.common.fluids.FluidHelpers;
import net.dries007.tfc.common.items.FluidContainerItem;
import net.dries007.tfc.common.player.IPlayerInfo;
import net.dries007.tfc.common.player.PlayerInfo;
import net.dries007.tfc.util.data.Drinkable;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.FastColor;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.IFluidHandlerItem;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import org.jetbrains.annotations.Nullable;
import org.labellum.mc.waterflasks.ConfigFlasks;

import java.util.function.Supplier;

import static org.labellum.mc.waterflasks.ConfigFlasks.SHIFT_EMPTY;
import static org.labellum.mc.waterflasks.setup.Registration.*;

public class FlaskItem extends FluidContainerItem {

    public static final int DEFAULT_DRINK = 100;

    private final Supplier<Integer> capacity;
    private final Supplier<? extends Item> broken;
    private final int drink;
    private final boolean breakable;

    public FlaskItem(Item.Properties prop, Supplier<Integer> capFunc, int drink, Supplier<? extends Item> broken, boolean breakable) {
        super(prop, capFunc, TFCTags.Fluids.USABLE_IN_JUG, false, () -> false);
        this.capacity = capFunc;
        this.drink = drink;
        this.broken = broken;
        this.breakable = breakable;
    }

    @Override
    public void onDestroyed(ItemEntity ie, DamageSource ds)
    {
        ie.level().playSound(null, ie.getOnPos(), FLASK_BREAK.get(), SoundSource.PLAYERS, 1.0f, 1.0f);
    }

    public static int getCapacity(ItemStack stack) {
        return ((FlaskItem)stack.getItem()).capacity.get();
    }

    @Override
    public int getMaxDamage(ItemStack stack) {
        if (!breakable) return 0;
        int factor = ConfigFlasks.DAMAGE_FACTOR.get();
        if (factor <= 0) return 0;
        return Math.max(1, capacity.get() / factor);
    }

    /**
     * Returns 1 - fraction full because model overrides are like that
     * @param stack Flask
     * @return fraction empty
     */
    public static float getEmptinessDisplay(ItemStack stack) {
        return 1.0f - getLiquidAmount(stack)/(float)getCapacity(stack);
    }

    public static int getLiquidAmount(ItemStack stack) {
        IFluidHandler handler = stack.getCapability(Capabilities.FluidHandler.ITEM);
        if (handler == null) {
            return 0;
        }
        else {
            return handler.getFluidInTank(0).getAmount();
        }
    }

    @Override
    public int getBarColor(ItemStack stack)
    {
        final FluidStack fluid = FluidHelpers.getContainedFluid(stack);
        if (!fluid.isEmpty())
        {
            final int color = RenderHelpers.getFluidColor(fluid);
            final int r = FastColor.ARGB32.red(color);
            final int g = FastColor.ARGB32.green(color);
            final int b = FastColor.ARGB32.blue(color);
            return FastColor.ARGB32.color(0, r, g, b);
        }
        int maxDamage = getMaxDamage(stack);
        if (maxDamage > 0) {
            return Mth.hsvToRgb(Math.max(0.0F, (1.0F - (float) stack.getDamageValue() / (float) maxDamage) / 3.0F), 1.0F, 1.0F);
        }
        return 0x7BF600;
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        return (getMaxDamage(stack) > 0 && stack.getDamageValue() > 0) || !FluidHelpers.getContainedFluid(stack).isEmpty();
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        int maxDamage = getMaxDamage(stack);
        if (maxDamage <= 0) {
            return FluidHelpers.getContainedFluid(stack).isEmpty() ? 0 : 13;
        }
        return Math.round(13.0F - (float) stack.getDamageValue() * 13.0F / (float) maxDamage);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand)
    {
        final ItemStack stack = player.getItemInHand(hand);

        // Do not use in creative game mode
        if (player.isCreative())
        {
            return InteractionResultHolder.pass(stack);
        }

        // Matches TFC FluidContainerItem.use(): try filling from the world first, then fall back
        final BlockHitResult hit = getPlayerPOVHitResult(level, player, ClipContext.Fluid.SOURCE_ONLY);
        if (FluidHelpers.transferBetweenWorldAndItem(stack, level, hit, player, hand, false, false, true))
        {
            return InteractionResultHolder.success(player.getItemInHand(hand));
        }

        // TFC only picks up from fluid source blocks into an empty container. Also top up a partially full flask
        // from a matching source (the flask's fluid handler refuses fluids that don't match its contents).
        if (hit.getType() == HitResult.Type.BLOCK && topUpFromSource(stack, level, hit.getBlockPos(), player, hand))
        {
            return InteractionResultHolder.success(player.getItemInHand(hand));
        }

        final IFluidHandler handler = stack.getCapability(Capabilities.FluidHandler.ITEM);
        if (handler == null)
        {
            return InteractionResultHolder.pass(stack);
        }
        if (handler.getFluidInTank(0).isEmpty())
        {
            return afterFillFailed(handler, level, player, stack, hand);
        }
        return afterEmptyFailed(handler, level, player, stack, hand);
    }

    private boolean topUpFromSource(ItemStack stack, Level level, BlockPos pos, Player player, InteractionHand hand)
    {
        final ItemStack copy = stack.copyWithCount(1);
        final IFluidHandlerItem handler = copy.getCapability(Capabilities.FluidHandler.ITEM);
        if (handler == null)
        {
            return false;
        }
        final FluidStack contained = handler.getFluidInTank(0);
        if (contained.isEmpty() || contained.getAmount() >= handler.getTankCapacity(0))
        {
            return false; // empty is handled by TFC, full has no room
        }
        // allowInfiniteSourceFilling must be false: with true, TFC offers Integer.MAX_VALUE and FluidComponent.fill()
        // overflows on content + input for a non-empty container, so nothing fills. false offers one bucket (1000 mB).
        if (FluidHelpers.pickupFluidInto(level, pos, level.getBlockState(pos), handler, false))
        {
            FluidHelpers.updateContainerItem(stack, handler, FluidHelpers.with(player, hand));
            return true;
        }
        return false;
    }

    @Override
    public ItemStack getCraftingRemainingItem(ItemStack stack) {
        ItemStack items = new ItemStack(this);
        items.setDamageValue(stack.getDamageValue());
        return items;
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity)
    {
        if (entity instanceof Player player)
        {
            final @Nullable IFluidHandler handler = stack.getCapability(Capabilities.FluidHandler.ITEM);
            if (handler != null)
            {
                final FluidStack drained = handler.drain(Integer.MAX_VALUE, IFluidHandler.FluidAction.SIMULATE);
                if (drained.getAmount() >= drink) {
                    FluidStack fluidConsumed = handler.drain(drink, IFluidHandler.FluidAction.EXECUTE);
                    final Drinkable drinkable = Drinkable.get(fluidConsumed.getFluid());
                    if (drinkable != null && !level.isClientSide)
                    {
                        drinkable.onDrink(player, fluidConsumed.getAmount());
                    }
                    // getMaxDamage() is 0 for red steel, or when damageFactor = 0 (unlimited uses). Vanilla would
                    // break an item with max damage 0 on the first hit, so skip damage entirely in that case.
                    if (getMaxDamage(stack) > 0 && level instanceof ServerLevel serverLevel)
                    {
                        final EquipmentSlot slot = LivingEntity.getSlotForHand(player.getUsedItemHand());
                        stack.hurtAndBreak(1, serverLevel, player, item -> {
                            player.onEquippedItemBroken(item, slot);
                            level.playSound(null, player.blockPosition(), FLASK_BREAK.get(), SoundSource.PLAYERS, 1.0f, 1.0f);
                            ItemHandlerHelper.giveItemToPlayer(player, new ItemStack(broken.get()));
                        });
                    }
                }
            }
        }
        return stack;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack)
    {
        return UseAnim.DRINK;
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity entity)
    {
        return 32;
    } // lavish copy indeed, magic numbers anyone?

    @Override
    protected InteractionResultHolder<ItemStack> afterEmptyFailed(IFluidHandler handler, Level level, Player player, ItemStack stack, InteractionHand hand)
    {
        // Shift-right-click empties the flask, if configured. Only reached when the flask holds fluid.
        if (player.isCrouching() && SHIFT_EMPTY.get())
        {
            level.playSound(player, player.blockPosition(), SoundEvents.BUCKET_EMPTY, SoundSource.PLAYERS, 0.5f, 1.2f);
            handler.drain(Integer.MAX_VALUE, IFluidHandler.FluidAction.EXECUTE);
            return InteractionResultHolder.consume(stack);
        }

        // Try to drink
        final Drinkable drinkable = Drinkable.get(handler.getFluidInTank(0).getFluid());
        if (drinkable != null)
        {
            final boolean isDrinkableWhenFull = ConfigFlasks.THIRSTY_DRINK.get() || drinkable.mayDrinkWhenFull();
            if (!isDrinkableWhenFull && IPlayerInfo.get(player).getThirst() >= PlayerInfo.MAX_THIRST)
            {
                // Don't drink if not thirsty
                return InteractionResultHolder.fail(stack);
            }
            if (handler.getFluidInTank(0).getAmount() >= drink)
            {
                return ItemUtils.startUsingInstantly(level, player, hand);
            }
        }
        return InteractionResultHolder.pass(stack);
    }
}
