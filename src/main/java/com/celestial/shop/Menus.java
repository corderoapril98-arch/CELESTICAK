package com.celestial.shop;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** All inventory GUIs of the shop. */
public final class Menus {
    private Menus() {}

    private static CelestialShop pl() { return CelestialShop.get(); }

    /* ------------------------------------------------------------ helpers */

    public abstract static class ShopHolder implements InventoryHolder {
        protected Inventory inventory;

        @Override
        public Inventory getInventory() { return inventory; }

        public abstract void click(Player p, int slot);
    }

    private static int rows(int r) { return Math.max(1, Math.min(6, r)); }

    private static String rep(String in, Map<String, String> ph) {
        if (in == null) return "";
        String out = in;
        if (ph != null) for (Map.Entry<String, String> e : ph.entrySet()) out = out.replace(e.getKey(), e.getValue());
        return out;
    }

    private static ItemStack icon(ConfigurationSection s, Map<String, String> ph) {
        Material m = Category.material(rep(s.getString("material", "STONE"), ph), Material.STONE);
        ItemStack it = new ItemStack(m, Math.max(1, Math.min(64, s.getInt("amount", 1))));
        ItemMeta meta = it.getItemMeta();
        if (meta != null) {
            String dn = s.getString("displayname");
            if (dn != null) meta.setDisplayName(Text.color(rep(dn, ph)));
            List<String> lore = s.getStringList("lore");
            if (!lore.isEmpty()) {
                List<String> out = new ArrayList<>();
                for (String l : lore) out.add(Text.color(rep(l, ph)));
                meta.setLore(out);
            }
            if (s.getBoolean("glow", false)) meta.setEnchantmentGlintOverride(true);
            it.setItemMeta(meta);
        }
        return it;
    }

    private static ItemStack iconOrDefault(ConfigurationSection s, Material m, String name) {
        if (s != null) return icon(s, null);
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(Text.color(name));
            it.setItemMeta(meta);
        }
        return it;
    }

    private static void fill(Inventory inv, ConfigurationSection f) {
        if (f == null || !f.getBoolean("enabled", false)) return;
        Material m = Category.material(f.getString("material", "BLACK_STAINED_GLASS_PANE"), Material.BLACK_STAINED_GLASS_PANE);
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(Text.color(f.getString("display-name", " ")));
            it.setItemMeta(meta);
        }
        for (int s : Text.slots(f.getString("slots", "0-" + (inv.getSize() - 1)), inv.getSize())) inv.setItem(s, it.clone());
    }

    private static String title(String key, String fallback, Map<String, String> ph) {
        return Text.color(rep(pl().getConfig().getString("gui-titles." + key, fallback), ph));
    }

    /* ------------------------------------------------------------ opening */

    public static void openMain(Player p) {
        MainHolder h = new MainHolder();
        p.openInventory(h.getInventory());
        pl().sound(p, "open-sound");
    }

    public static void openCategory(Player p, Category c, int page) {
        String perm = c.permission();
        if (perm != null && !perm.isEmpty() && !p.hasPermission(perm)) {
            pl().send(p, "no-access", "permission", perm);
            pl().sound(p, "failed-sound");
            return;
        }
        CategoryHolder h = new CategoryHolder(c, Math.max(1, Math.min(page, c.pages())));
        p.openInventory(h.getInventory());
        pl().sound(p, "open-sound");
    }

    public static void openShards(Player p) {
        if (!pl().shardsEnabled()) {
            pl().send(p, "shards-unavailable");
            pl().sound(p, "failed-sound");
            return;
        }
        ShardsHolder h = new ShardsHolder();
        p.openInventory(h.getInventory());
        pl().sound(p, "open-sound");
    }

    /* ------------------------------------------------------------ main menu */

    public static final class MainHolder extends ShopHolder {
        private final Map<Integer, String[]> actions = new HashMap<>();

        MainHolder() {
            ConfigurationSection mm = pl().mainGui().getConfigurationSection("main-menu");
            int rows = rows(mm == null ? 3 : mm.getInt("rows", 3));
            inventory = Bukkit.createInventory(this, rows * 9, title("main", "&8ᴄᴇʟᴇѕᴛɪᴄ ѕʜᴏᴘ", null));
            if (mm == null) return;
            fill(inventory, mm.getConfigurationSection("fill"));

            ConfigurationSection cats = mm.getConfigurationSection("categories");
            if (cats != null) {
                for (String key : cats.getKeys(false)) {
                    ConfigurationSection s = cats.getConfigurationSection(key);
                    if (s == null) continue;
                    int slot = s.getInt("slot", -1);
                    if (slot < 0 || slot >= inventory.getSize()) continue;
                    inventory.setItem(slot, icon(s, null));
                    actions.put(slot, new String[]{s.getString("action", key), s.getString("command", "")});
                }
            }

            if (pl().shardsEnabled()) {
                ConfigurationSection sm = pl().shardsCfg().getConfigurationSection("main-menu");
                if (sm != null) {
                    int slot = sm.getInt("slot", -1);
                    if (slot >= 0 && slot < inventory.getSize()) {
                        inventory.setItem(slot, icon(sm, null));
                        actions.put(slot, new String[]{"__shards", ""});
                    }
                }
            }
        }

        @Override
        public void click(Player p, int slot) {
            String[] a = actions.get(slot);
            if (a == null) return;
            pl().sound(p, "click-sound");
            String cmd = a[1] == null ? "" : a[1].trim();
            if (!cmd.isEmpty()) {
                p.closeInventory();
                p.performCommand(cmd.replace("%player%", p.getName()));
                return;
            }
            if (a[0].equals("__shards")) {
                openShards(p);
                return;
            }
            Category c = pl().category(a[0]);
            if (c == null) {
                pl().send(p, "shop-unavailable");
                pl().sound(p, "failed-sound");
                return;
            }
            openCategory(p, c, 1);
        }
    }

    /* ------------------------------------------------------------ category */

    public static final class CategoryHolder extends ShopHolder {
        private final Category category;
        private final int page;
        private final Map<Integer, ShopItem> shown = new HashMap<>();
        private final Map<Integer, String> nav = new HashMap<>();

        CategoryHolder(Category c, int page) {
            this.category = c;
            this.page = page;

            Map<String, String> ph = new HashMap<>();
            ph.put("%page%", String.valueOf(page));
            ph.put("%category%", pl().categoryName(c.key()));
            String raw = pl().getConfig().contains("gui-titles." + c.key()) ? c.key() : "default";
            inventory = Bukkit.createInventory(this, c.rows() * 9,
                    title(raw, "&8ᴄᴇʟᴇѕᴛɪᴄ ѕʜᴏᴘ - %category% %page%", ph));

            int size = inventory.getSize();
            for (ShopItem it : c.items()) {
                if (it.page() != page || it.slot() < 0 || it.slot() >= size) continue;
                inventory.setItem(it.slot(), pl().display(it));
                shown.put(it.slot(), it);
            }

            ConfigurationSection cfg = c.config();
            int backSlot = cfg.getInt("back-button.slot", size - 9);
            int prevSlot = cfg.getInt("icons.previous-page-slot", size - 9);
            int nextSlot = cfg.getInt("icons.next-page-slot", size - 1);

            if (page > 1 && prevSlot >= 0 && prevSlot < size) {
                inventory.setItem(prevSlot, iconOrDefault(cfg.getConfigurationSection("icons.previous-page"), Material.ARROW, "&#00fc88ᴘʀᴇᴠɪᴏᴜѕ"));
                nav.put(prevSlot, "prev");
            }
            if (!(page > 1 && backSlot == prevSlot) && backSlot >= 0 && backSlot < size) {
                inventory.setItem(backSlot, iconOrDefault(cfg.getConfigurationSection("back-button"), Material.RED_STAINED_GLASS_PANE, "&#FF0000ʙᴀᴄᴋ"));
                nav.put(backSlot, "back");
            }
            if (page < c.pages() && nextSlot >= 0 && nextSlot < size) {
                inventory.setItem(nextSlot, iconOrDefault(cfg.getConfigurationSection("icons.next-page"), Material.ARROW, "&#00fc88ɴᴇxᴛ"));
                nav.put(nextSlot, "next");
            }
        }

        @Override
        public void click(Player p, int slot) {
            String n = nav.get(slot);
            if (n != null) {
                pl().sound(p, "click-sound");
                switch (n) {
                    case "back" -> openMain(p);
                    case "prev" -> openCategory(p, category, page - 1);
                    case "next" -> openCategory(p, category, page + 1);
                    default -> { }
                }
                return;
            }
            ShopItem it = shown.get(slot);
            if (it == null) return;
            pl().sound(p, "click-sound");
            ConfirmHolder ch = new ConfirmHolder(category, it);
            p.openInventory(ch.getInventory());
        }
    }

    /* ------------------------------------------------------------ confirm (money) */

    public static final class ConfirmHolder extends ShopHolder {
        private static final Pattern ACTION = Pattern.compile("(add|remove)(\\d+)");

        private final Category category;
        private final ShopItem item;
        private final ConfigurationSection menu;
        private final Map<Integer, String> acts = new HashMap<>();
        private int qty = 1;

        ConfirmHolder(Category c, ShopItem item) {
            this.category = c;
            this.item = item;
            this.menu = pl().buyGui().getConfigurationSection("confirm-menu");
            int rows = rows(menu == null ? 3 : menu.getInt("rows", 3));
            inventory = Bukkit.createInventory(this, rows * 9, title("confirm", "&8ᴄᴇʟᴇѕᴛɪᴄ ѕʜᴏᴘ - ʙᴜʏɪɴɢ", null));
            render();
        }

        private int maxQty() { return Math.max(1, pl().getConfig().getInt("max-amount", 64)); }

        private void render() {
            inventory.clear();
            acts.clear();
            if (menu == null) return;
            fill(inventory, pl().buyGui().getConfigurationSection("fill"));

            int total = item.stack().getAmount() * qty;
            double cost = item.price() * qty;
            Map<String, String> ph = new HashMap<>();
            ph.put("%price%", pl().formatPrice(cost));
            ph.put("%amount%", String.valueOf(total));
            ph.put("%clicked-item%", item.stack().getType().name());
            ph.put("%clicked-name%", pl().itemName(item.stack()));
            ph.put("%clicked-amount%", String.valueOf(item.stack().getAmount()));

            for (String key : menu.getKeys(false)) {
                ConfigurationSection s = menu.getConfigurationSection(key);
                if (s == null) continue;
                int slot = s.getInt("slot", -1);
                if (slot < 0 || slot >= inventory.getSize()) continue;

                if (key.equals("item-purchase")) {
                    ItemStack it = item.stack().clone();
                    it.setAmount(Math.max(1, Math.min(it.getMaxStackSize(), total)));
                    ItemMeta meta = it.getItemMeta();
                    if (meta != null) {
                        List<String> lore = new ArrayList<>();
                        for (String l : s.getStringList("lore")) lore.add(Text.color(rep(l, ph)));
                        if (!lore.isEmpty()) meta.setLore(lore);
                        it.setItemMeta(meta);
                    }
                    inventory.setItem(slot, it);
                } else if (key.equals("confirm-purchase")) {
                    inventory.setItem(slot, icon(s, ph));
                    acts.put(slot, "confirm");
                } else if (key.equals("decline-purchase")) {
                    inventory.setItem(slot, icon(s, ph));
                    acts.put(slot, "decline");
                } else {
                    String action = s.getString("action", "");
                    Matcher m = ACTION.matcher(action);
                    if (m.matches()) {
                        inventory.setItem(slot, icon(s, ph));
                        acts.put(slot, m.group(1) + ":" + m.group(2));
                    }
                }
            }
        }

        @Override
        public void click(Player p, int slot) {
            String a = acts.get(slot);
            if (a == null) return;
            if (a.equals("decline")) {
                pl().sound(p, "decline-sound");
                openCategory(p, category, item.page());
                return;
            }
            if (a.equals("confirm")) {
                if (pl().purchase(p, item, qty)) p.closeInventory();
                return;
            }
            String[] parts = a.split(":");
            int n = Integer.parseInt(parts[1]);
            qty = parts[0].equals("add") ? qty + n : qty - n;
            qty = Math.max(1, Math.min(maxQty(), qty));
            pl().sound(p, "click-sound");
            render();
        }
    }

    /* ------------------------------------------------------------ shard shop */

    public static final class ShardsHolder extends ShopHolder {
        private final Map<Integer, ShardItem> shown = new HashMap<>();
        private final int backSlot;

        ShardsHolder() {
            ConfigurationSection sec = pl().shardsCfg().getConfigurationSection("shard-shop");
            int rows = rows(sec == null ? 3 : sec.getInt("rows", 3));
            inventory = Bukkit.createInventory(this, rows * 9, title("shards", "&8ᴄᴇʟᴇѕᴛɪᴄ ѕʜᴏᴘ - ꜱʜᴀʀᴅ ꜱʜᴏᴘ", null));
            backSlot = sec == null ? rows * 9 - 9 : sec.getInt("back-button-slot", rows * 9 - 9);

            for (ShardItem si : pl().shardItems()) {
                if (si.slot < 0 || si.slot >= inventory.getSize()) continue;
                ItemStack it = new ItemStack(si.material, Math.min(64, si.amount));
                ItemMeta meta = it.getItemMeta();
                if (meta != null) {
                    meta.setDisplayName(Text.color(si.displayName));
                    meta.setLore(Text.color(si.lore));
                    if (si.glow) meta.setEnchantmentGlintOverride(true);
                    it.setItemMeta(meta);
                }
                inventory.setItem(si.slot, it);
                shown.put(si.slot, si);
            }
            if (backSlot >= 0 && backSlot < inventory.getSize()) {
                inventory.setItem(backSlot, iconOrDefault(null, Material.RED_STAINED_GLASS_PANE, "&#FF0000ʙᴀᴄᴋ"));
            }
        }

        @Override
        public void click(Player p, int slot) {
            if (slot == backSlot) {
                pl().sound(p, "click-sound");
                openMain(p);
                return;
            }
            ShardItem si = shown.get(slot);
            if (si == null) return;
            pl().sound(p, "click-sound");
            p.openInventory(new ShardConfirmHolder(si).getInventory());
        }
    }

    public static final class ShardConfirmHolder extends ShopHolder {
        private final ShardItem item;
        private final Map<Integer, String> acts = new HashMap<>();

        ShardConfirmHolder(ShardItem item) {
            this.item = item;
            ConfigurationSection menu = pl().shardsBuyGui().getConfigurationSection("confirm-menu");
            int rows = rows(menu == null ? 3 : menu.getInt("rows", 3));
            inventory = Bukkit.createInventory(this, rows * 9, title("shards-confirm", "&8ᴄᴇʟᴇѕᴛɪᴄ ѕʜᴏᴘ - ʙᴜʏɪɴɢ ꜱʜᴀʀᴅ", null));
            if (menu == null) return;
            fill(inventory, pl().shardsBuyGui().getConfigurationSection("fill"));

            Map<String, String> ph = new HashMap<>();
            ph.put("%price%", String.valueOf(item.price));
            ph.put("%amount%", String.valueOf(item.amount));
            ph.put("%clicked-item%", item.material.name());
            ph.put("%clicked-name%", Text.color(item.displayName));
            ph.put("%clicked-amount%", String.valueOf(item.amount));

            for (String key : menu.getKeys(false)) {
                ConfigurationSection s = menu.getConfigurationSection(key);
                if (s == null) continue;
                int slot = s.getInt("slot", -1);
                if (slot < 0 || slot >= inventory.getSize()) continue;
                if (key.equals("item-purchase")) {
                    ItemStack it = new ItemStack(item.material, Math.min(64, item.amount));
                    ItemMeta meta = it.getItemMeta();
                    if (meta != null) {
                        meta.setDisplayName(Text.color(item.displayName));
                        List<String> lore = new ArrayList<>();
                        for (String l : s.getStringList("lore")) lore.add(Text.color(rep(l, ph)));
                        meta.setLore(lore);
                        if (item.glow) meta.setEnchantmentGlintOverride(true);
                        it.setItemMeta(meta);
                    }
                    inventory.setItem(slot, it);
                } else if (key.equals("confirm-purchase")) {
                    inventory.setItem(slot, icon(s, ph));
                    acts.put(slot, "confirm");
                } else if (key.equals("decline-purchase")) {
                    inventory.setItem(slot, icon(s, ph));
                    acts.put(slot, "decline");
                }
            }
        }

        @Override
        public void click(Player p, int slot) {
            String a = acts.get(slot);
            if (a == null) return;
            if (a.equals("decline")) {
                pl().sound(p, "decline-sound");
                openShards(p);
                return;
            }
            if (pl().purchaseShard(p, item)) p.closeInventory();
        }
    }
}
