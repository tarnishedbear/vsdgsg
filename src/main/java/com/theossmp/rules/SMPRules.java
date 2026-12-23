package com.theossmp.rules;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.enchantment.EnchantItemEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Recipe;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.*;

public class SMPRules extends JavaPlugin implements Listener, CommandExecutor, TabCompleter {

    private final Map<String, Long> cooldowns = new HashMap<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        getServer().getPluginManager().registerEvents(this, this);

        if (getCommand("dimension") != null) {
            getCommand("dimension").setExecutor(this);
            getCommand("dimension").setTabCompleter(this);
        }
        if (getCommand("smprules") != null) {
            getCommand("smprules").setExecutor(this);
            getCommand("smprules").setTabCompleter(this);
        }

        if (getConfig().getBoolean("gapple-4-gold-recipe", true)) {
            registerFourGoldGappleRecipe();
        }
    }

    private void registerFourGoldGappleRecipe() {
        // Remove vanilla golden apple recipe so only 4-gold works
        Iterator<Recipe> it = Bukkit.recipeIterator();
        while (it.hasNext()) {
            Recipe r = it.next();
            if (r != null && r.getResult().getType() == Material.GOLDEN_APPLE) {
                it.remove();
            }
        }

        NamespacedKey key = new NamespacedKey(this, "golden_apple_4_gold");
        Bukkit.removeRecipe(key);

        ShapedRecipe recipe = new ShapedRecipe(key, new ItemStack(Material.GOLDEN_APPLE, 1));
        recipe.shape(" G ", "GAG", " G ");
        recipe.setIngredient('G', Material.GOLD_INGOT);
        recipe.setIngredient('A', Material.APPLE);
        Bukkit.addRecipe(recipe);
    }

    // --- ENCHANTMENT CAPS & BANS ---
    private void sanitizeItem(ItemStack item) {
        if (item == null || item.getType() == Material.AIR || !item.hasItemMeta()) return;
        ItemMeta meta = item.getItemMeta();
        boolean changed = false;

        int maxProt = getConfig().getInt("enchants.max-protection", 3);
        int maxSharp = getConfig().getInt("enchants.max-sharpness", 4);
        int maxDensity = getConfig().getInt("enchants.max-density", 3);
        boolean allowFireAspect = getConfig().getBoolean("enchants.allow-fire-aspect", false);
        boolean allowFlame = getConfig().getBoolean("enchants.allow-flame", false);

        if (meta instanceof EnchantmentStorageMeta bookMeta) {
            changed |= sanitizeMap(bookMeta.getStoredEnchants(), bookMeta::addStoredEnchant, bookMeta::removeStoredEnchant,
                    maxProt, maxSharp, maxDensity, allowFireAspect, allowFlame);
        } else {
            changed |= sanitizeMap(meta.getEnchants(), (e, l) -> meta.addEnchant(e, l, true), meta::removeEnchant,
                    maxProt, maxSharp, maxDensity, allowFireAspect, allowFlame);
        }

        if (changed) {
            item.setItemMeta(meta);
        }
    }

    private interface EnchAdder { void add(Enchantment e, int lvl); }
    private interface EnchRemover { void remove(Enchantment e); }

    private boolean sanitizeMap(Map<Enchantment, Integer> enchants, EnchAdder add, EnchRemover remove,
                                int maxProt, int maxSharp, int maxDensity, boolean allowFireAspect, boolean allowFlame) {
        boolean changed = false;
        for (Map.Entry<Enchantment, Integer> entry : new HashMap<>(enchants).entrySet()) {
            Enchantment e = entry.getKey();
            int lvl = entry.getValue();

            if (!allowFireAspect && e.equals(Enchantment.FIRE_ASPECT)) {
                remove.remove(e); changed = true;
            } else if (!allowFlame && e.equals(Enchantment.FLAME)) {
                remove.remove(e); changed = true;
            } else if (e.equals(Enchantment.PROTECTION) && lvl > maxProt) {
                remove.remove(e); add.add(e, maxProt); changed = true;
            } else if (e.equals(Enchantment.SHARPNESS) && lvl > maxSharp) {
                remove.remove(e); add.add(e, maxSharp); changed = true;
            } else if (e.equals(Enchantment.DENSITY) && lvl > maxDensity) {
                remove.remove(e); add.add(e, maxDensity); changed = true;
            }
        }
        return changed;
    }

    @EventHandler
    public void onEnchant(EnchantItemEvent event) {
        Map<Enchantment, Integer> map = event.getEnchantsToAdd();
        int maxProt = getConfig().getInt("enchants.max-protection", 3);
        int maxSharp = getConfig().getInt("enchants.max-sharpness", 4);
        int maxDensity = getConfig().getInt("enchants.max-density", 3);

        if (!getConfig().getBoolean("enchants.allow-fire-aspect", false)) map.remove(Enchantment.FIRE_ASPECT);
        if (!getConfig().getBoolean("enchants.allow-flame", false)) map.remove(Enchantment.FLAME);

        if (map.getOrDefault(Enchantment.PROTECTION, 0) > maxProt) map.put(Enchantment.PROTECTION, maxProt);
        if (map.getOrDefault(Enchantment.SHARPNESS, 0) > maxSharp) map.put(Enchantment.SHARPNESS, maxSharp);
        if (map.getOrDefault(Enchantment.DENSITY, 0) > maxDensity) map.put(Enchantment.DENSITY, maxDensity);
    }

    @EventHandler
    public void onAnvil(PrepareAnvilEvent event) {
        ItemStack result = event.getResult();
        if (result != null) sanitizeItem(result);
    }

    @EventHandler
    public void onInvClick(InventoryClickEvent event) {
        sanitizeItem(event.getCurrentItem());
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        for (ItemStack item : event.getPlayer().getInventory().getContents()) {
            sanitizeItem(item);
        }
    }

    // --- COOLDOWNS (Pearl 30s, Mace 2m, Spear 15s) ---
    private boolean isOnCooldown(Player p, String key, int seconds) {
        String id = p.getUniqueId() + ":" + key;
        long now = System.currentTimeMillis();
        long expiry = cooldowns.getOrDefault(id, 0L);
        if (expiry > now) {
            long left = (expiry - now) / 1000L + 1;
            p.sendActionBar(Component.text(key.toUpperCase() + " Cooldown: " + left + "s", NamedTextColor.RED));
            return true;
        }
        cooldowns.put(id, now + (seconds * 1000L));
        return false;
    }

    private boolean isSpear(Material mat) {
        return mat.name().endsWith("_SPEAR");
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPearlThrow(ProjectileLaunchEvent event) {
        if (!(event.getEntity().getShooter() instanceof Player p)) return;
        if (event.getEntity().getType().name().equals("ENDER_PEARL")) {
            int cd = getConfig().getInt("cooldowns.ender-pearl", 30);
            if (isOnCooldown(p, "pearl", cd)) {
                event.setCancelled(true);
            } else {
                p.setCooldown(Material.ENDER_PEARL, cd * 20);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onMelee(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player p)) return;
        ItemStack hand = p.getInventory().getItemInMainHand();
        sanitizeItem(hand);

        if (hand.getType() == Material.MACE) {
            int cd = getConfig().getInt("cooldowns.mace", 120);
            if (isOnCooldown(p, "mace", cd)) {
                event.setCancelled(true);
            } else {
                p.setCooldown(Material.MACE, cd * 20);
            }
        } else if (isSpear(hand.getType())) {
            int cd = getConfig().getInt("cooldowns.spear", 15);
            if (isOnCooldown(p, "spear", cd)) {
                event.setCancelled(true);
            } else {
                p.setCooldown(hand.getType(), cd * 20);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onSpearUse(PlayerInteractEvent event) {
        ItemStack item = event.getItem();
        if (item != null && isSpear(item.getType())) {
            int cd = getConfig().getInt("cooldowns.spear", 15);
            if (isOnCooldown(event.getPlayer(), "spear", cd)) {
                event.setCancelled(true);
            } else {
                event.getPlayer().setCooldown(item.getType(), cd * 20);
            }
        }
    }

    // --- NETHER / END LOCK ---
    @EventHandler
    public void onPortal(PlayerPortalEvent event) {
        if (event.getTo() == null || event.getTo().getWorld() == null) return;
        World.Environment env = event.getTo().getWorld().getEnvironment();

        if (env == World.Environment.NETHER && getConfig().getBoolean("dimensions.nether-locked", true)) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(Component.text("The Nether is currently LOCKED!", NamedTextColor.RED));
        } else if (env == World.Environment.THE_END && getConfig().getBoolean("dimensions.end-locked", true)) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(Component.text("The End is currently LOCKED!", NamedTextColor.RED));
        }
    }

    // --- COMMANDS ---
    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!sender.hasPermission("smprules.admin")) {
            sender.sendMessage(Component.text("OP only.", NamedTextColor.RED));
            return true;
        }

        if (cmd.getName().equalsIgnoreCase("smprules")) {
            reloadConfig();
            if (getConfig().getBoolean("gapple-4-gold-recipe", true)) {
                registerFourGoldGappleRecipe();
            }
            sender.sendMessage(Component.text("SMPRules config reloaded.", NamedTextColor.GREEN));
            return true;
        }

        if (cmd.getName().equalsIgnoreCase("dimension")) {
            if (args.length < 2) {
                sender.sendMessage(Component.text("Usage: /dimension <nether|end> <lock|unlock|status>", NamedTextColor.YELLOW));
                return true;
            }
            String dim = args[0].toLowerCase();
            String action = args[1].toLowerCase();
            if (!dim.equals("nether") && !dim.equals("end")) {
                sender.sendMessage(Component.text("Use 'nether' or 'end'.", NamedTextColor.RED));
                return true;
            }
            String path = "dimensions." + dim + "-locked";
            switch (action) {
                case "lock" -> {
                    getConfig().set(path, true);
                    saveConfig();
                    Bukkit.broadcast(Component.text(dim.toUpperCase() + " has been LOCKED by an admin!", NamedTextColor.RED));
                }
                case "unlock" -> {
                    getConfig().set(path, false);
                    saveConfig();
                    Bukkit.broadcast(Component.text(dim.toUpperCase() + " has been UNLOCKED by an admin!", NamedTextColor.GREEN));
                }
                case "status" -> {
                    boolean locked = getConfig().getBoolean(path, true);
                    sender.sendMessage(Component.text(dim.toUpperCase() + ": " + (locked ? "LOCKED" : "UNLOCKED"),
                            locked ? NamedTextColor.RED : NamedTextColor.GREEN));
                }
                default -> sender.sendMessage(Component.text("Use lock, unlock, or status.", NamedTextColor.RED));
            }
            return true;
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        if (!sender.hasPermission("smprules.admin")) return List.of();
        if (cmd.getName().equalsIgnoreCase("smprules") && args.length == 1) return List.of("reload");
        if (cmd.getName().equalsIgnoreCase("dimension")) {
            if (args.length == 1) return List.of("nether", "end");
            if (args.length == 2) return List.of("lock", "unlock", "status");
        }
        return List.of();
    }
}
