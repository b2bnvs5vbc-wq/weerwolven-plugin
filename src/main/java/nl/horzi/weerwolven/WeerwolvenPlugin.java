package nl.horzi.weerwolven;

import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.BookMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.util.*;

public class WeerwolvenPlugin extends JavaPlugin implements Listener, CommandExecutor {

    private static final String WEERWOLVEN_WORLD_NAME = "Weerwolven";
    private static final String GAME_BOOK_TAG = "STAFF VS WOLVEN - Dagboek";
    private static final String GAME_ARMOR_TAG = "WW_KLEUR_ARMOUR";
    private static final int MIN_PLAYERS_FOR_BEWAKER = 6;

    public enum TeamType {
        GOED("Goed", ChatColor.GREEN, Material.EMERALD),
        SLECHT("Slecht", ChatColor.RED, Material.REDSTONE),
        NEUTRAAL("Neutraal", ChatColor.GOLD, Material.COPPER_INGOT);

        private final String label;
        private final ChatColor color;
        private final Material guiMaterial;

        TeamType(String label, ChatColor color, Material guiMaterial) {
            this.label = label;
            this.color = color;
            this.guiMaterial = guiMaterial;
        }

        public String getLabel() { return label; }
        public ChatColor getColor() { return color; }
        public Material getGuiMaterial() { return guiMaterial; }
    }

    public enum PlayerColor {
        AQUA("Aqua", "aqua", ChatColor.AQUA, Color.AQUA, 133.5, 69.0, 53.5),
        BLAUW("Blauw", "blauw", ChatColor.BLUE, Color.BLUE, 86.5, 69.0, 36.5),
        GEEL("Geel", "geel", ChatColor.YELLOW, Color.YELLOW, 155.5, 69.0, 7.5),
        GROEN("Groen", "groen", ChatColor.DARK_GREEN, Color.GREEN, 155.5, 69.0, 38.5),
        LICHTGROEN("Lichtgroen", "lichtgroen", ChatColor.GREEN, Color.LIME, 86.5, 69.0, 5.5),
        ORANJE("Oranje", "oranje", ChatColor.GOLD, Color.ORANGE, 136.5, 69.0, -11.5),
        ROOD("Rood", "rood", ChatColor.RED, Color.RED, 102.5, 69.0, 53.5),
        ROZE("Roze", "roze", ChatColor.LIGHT_PURPLE, Color.FUCHSIA, 105.5, 69.0, -11.5);

        private final String displayName;
        private final String lpGroup;
        private final ChatColor chatColor;
        private final Color armorColor;
        private final double houseX;
        private final double houseY;
        private final double houseZ;

        PlayerColor(String displayName, String lpGroup, ChatColor chatColor, Color armorColor, double houseX, double houseY, double houseZ) {
            this.displayName = displayName;
            this.lpGroup = lpGroup;
            this.chatColor = chatColor;
            this.armorColor = armorColor;
            this.houseX = houseX;
            this.houseY = houseY;
            this.houseZ = houseZ;
        }

        public String getDisplayName() { return displayName; }
        public String getLpGroup() { return lpGroup; }
        public ChatColor getChatColor() { return chatColor; }
        public Color getArmorColor() { return armorColor; }

        public Location toHouseLocation(World world) {
            return new Location(world, houseX, houseY, houseZ);
        }
    }

    public enum Stage {
        GEEN("Geen"),
        NACHT("Nacht"),
        TERUG_NAAR_HUIS("Terug naar Huis"),
        DAG_KLETSEN("Dag - Kletsen"),
        DAG_VERGADEREN("Dag - Vergaderen"),
        DAG_STEMMEN("Dag - Stemmen"),
        STEMBUS_WACHT("Stembus Wacht"),
        RECHTBANK_SPEECH("Rechtbank Speech"),
        VERDICT_STEMMING("Schuldig / Onschuldig");

        private final String label;

        Stage(String label) {
            this.label = label;
        }

        public String getLabel() { return label; }
    }

    public enum Role {
        DORPELING("Dorpeling", TeamType.GOED, "Standaard rol. Zoek de weerwolven en stem in de stemfase."),
        DOKTER("Dokter", TeamType.GOED, "Kan maximaal 1x per spel een speler genezen (/ww genees <speler>)."),
        BURGEMEESTER("Burgemeester", TeamType.GOED, "Heeft dubbel stemgewicht en beslist bij gelijkspel."),
        RAAF("Raaf", TeamType.GOED, "Kiest een speler (/ww raaf <speler>) die +2 extra stemmen tegen krijgt."),
        OMA("Oma", TeamType.GOED,
                "Gebruik /ww oma <naam> en loop echt naar dat huis toe. Is het een wolf, dan ga je direct dood. "
                        + "Komen wolven naar het huis waar jij verstopt zit, dan ga je NIET dood omdat je goed verstopt bent."),
        BUILDER("Builder", TeamType.GOED, "Kan maximaal 1x per spel een speler beschermen (/ww bouw <speler>) tegen 1 aanval."),
        BEWAKER("Bewaker", TeamType.GOED,
                "Alleen vanaf 6+ spelers. Zet elke nacht een val neer (of kies /ww val <naam>). "
                        + "Als een wolf naar dat huis komt en /ww kill <naam> doet, sterft de wolf en wordt het direct dag."),

        WEERWOLF("Weerwolf", TeamType.SLECHT, "Kan 's nachts een speler vermoorden: ga met /ww kill naar het huis en gebruik /ww vermoord <naam>."),
        PRAATWOLF("Praatwolf", TeamType.SLECHT, "Weerwolf die 's nachts kan vermoorden (/ww kill + /ww vermoord <naam>) en bij vergaderen een geheim woord gebruikt."),
        OPPERWOLF("Opperwolf", TeamType.SLECHT, "Leider van de wolven; kan 's nachts vermoorden (/ww kill + /ww vermoord <naam>) en 1x iemand bijten (/ww bijt <speler>)."),

        NAR("Nar", TeamType.NEUTRAAL, "Wil bij een stemming worden weggestemd om zelf direct te winnen."),
        CREEPER("Creeper", TeamType.NEUTRAAL, "Als je door een weerwolf wordt gedood, ontplof je en sterft de weerwolf ook."),
        KILLER("Killer", TeamType.NEUTRAAL, "Krijgt een doelwit en wint direct als dat doelwit wordt weggestemd."),
        SABOTEUR("Saboteur", TeamType.NEUTRAAL, "Laat een speler (/ww saboteer <speler>) niet praten en niet stemmen.");

        private final String name;
        private final TeamType team;
        private final String description;

        Role(String name, TeamType team, String description) {
            this.name = name;
            this.team = team;
            this.description = description;
        }

        public String getName() { return name; }
        public TeamType getTeam() { return team; }
        public String getDescription() { return description; }
    }

    private static final int NACHT_SECONDEN = 120; // 2 minuten
    private static final int TERUG_NAAR_HUIS_SECONDEN = 30;
    private static final int DAG_KLETSEN_SECONDEN = 90;       // 1,5 min
    private static final int DAG_VERGADEREN_SECONDEN = 90;    // 1,5 min
    private static final int DAG_STEMMEN_SECONDEN = 30;
    private static final int STEMBUS_WACHT_SECONDEN = 15;
    private static final int RECHTBANK_SPEECH_SECONDEN = 120; // 2 min

    private static final List<String> PRAATWOLF_WOORDEN = List.of(
            "Teamleider", "Staff event", "Boekenwinkel", "Café", "Bomen",
            "Kampvuur", "Eiland", "Kerst", "Bedwars", "Skyblock", "Survival"
    );

    private final Map<UUID, Role> playerRoles = new HashMap<>();
    private final Map<UUID, PlayerColor> playerColors = new HashMap<>();
    private final Set<UUID> alivePlayers = new HashSet<>();
    private final Set<UUID> eliminatedPlayers = new HashSet<>();
    private final Map<UUID, UUID> votes = new HashMap<>();
    private final Set<UUID> skippedVotes = new HashSet<>();
    private final Set<UUID> sabotagedPlayers = new HashSet<>();
    private final Map<UUID, UUID> killerTargets = new HashMap<>();
    private final Map<UUID, String> praatwolfWords = new HashMap<>();
    private final Set<UUID> doctorUsed = new HashSet<>();
    private final Set<UUID> builderUsed = new HashSet<>();
    private final Set<UUID> opperwolfUsed = new HashSet<>();
    private final Map<UUID, Integer> extraVotes = new HashMap<>();
    private final Set<UUID> protectedPlayers = new HashSet<>();
    private final Map<UUID, Scoreboard> playerScoreboards = new HashMap<>();

    // Bewaker val per nacht: bewakerId -> doelwitId (huis waar de val staat)
    private final Map<UUID, UUID> bewakerTrapTargets = new HashMap<>();

    // Secret wolf kills during night: player goes straight to spectator, resolved at dawn
    private final Set<UUID> nightKilledPlayers = new HashSet<>();

    // Pending murder confirmation per wolf (/ww vermoord <naam>)
    private final Map<UUID, UUID> pendingMurderConfirm = new HashMap<>();

    // Admin selected target per admin UUID
    private final Map<UUID, UUID> adminSelectedTarget = new HashMap<>();

    // Verdict vote
    private final Map<UUID, Boolean> verdictVotes = new HashMap<>();
    private UUID accusedPlayerId = null;
    private String accusedDisplayName = null;

    private boolean gameActive = false;
    private boolean timerPaused = false;
    private boolean globalChatMuted = false;
    private Stage currentStage = Stage.GEEN;
    private int dayCounter = 1;
    private int secondsLeft = 0;
    private BukkitTask cycleTask;
    private final List<BukkitTask> scheduledTasks = new ArrayList<>();

    private final Random random = new Random();

    @Override
    public void onEnable() {
        getServer().getPluginManager().registerEvents(this, this);
        Objects.requireNonNull(getCommand("ww")).setExecutor(this);
        getLogger().info("STAFF VS WOLVEN plugin succesvol ingeschakeld.");
    }

    @Override
    public void onDisable() {
        clearNightMusic();
        setNameTagsHidden(false);
        removeAllLuckPermsColors();
        clearAllGameItemsAndScoreboards();
        stopCycleTask();
        cancelScheduledTasks();
    }

    private void stopCycleTask() {
        if (cycleTask != null) {
            cycleTask.cancel();
            cycleTask = null;
        }
    }

    private void cancelScheduledTasks() {
        for (BukkitTask task : scheduledTasks) {
            if (task != null) task.cancel();
        }
        scheduledTasks.clear();
    }

    private void runLater(long delayTicks, Runnable runnable) {
        BukkitTask task = Bukkit.getScheduler().runTaskLater(this, runnable, delayTicks);
        scheduledTasks.add(task);
    }

    private boolean isAdmin(Player p) {
        return p.isOp() || p.hasPermission("weerwolven.admin");
    }

    private boolean isWolfRole(Role role) {
        return role == Role.WEERWOLF || role == Role.PRAATWOLF || role == Role.OPPERWOLF;
    }

    private World getWeerwolvenWorld(Player fallbackPlayer) {
        World world = Bukkit.getWorld(WEERWOLVEN_WORLD_NAME);
        if (world != null) return world;
        return fallbackPlayer != null ? fallbackPlayer.getWorld() : Bukkit.getWorlds().get(0);
    }

    private void sendMessageToWolves(String msg) {
        for (UUID id : alivePlayers) {
            if (isWolfRole(playerRoles.get(id))) {
                Player wolf = Bukkit.getPlayer(id);
                if (wolf != null && !isPlayerEliminatedOrDead(wolf)) {
                    wolf.sendMessage(msg);
                }
            }
        }
    }

    private ItemStack createColoredLeatherPiece(Material material, PlayerColor color, String label) {
        ItemStack item = new ItemStack(material);
        ItemMeta rawMeta = item.getItemMeta();
        if (rawMeta instanceof LeatherArmorMeta meta) {
            meta.setColor(color.getArmorColor());
            meta.setDisplayName(color.getChatColor() + "" + ChatColor.BOLD + color.getDisplayName() + " " + label);
            meta.setLore(List.of(ChatColor.DARK_GRAY + GAME_ARMOR_TAG));
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack createPlayerDiaryBook(Player p, PlayerColor color) {
        ItemStack book = new ItemStack(Material.WRITABLE_BOOK);
        BookMeta meta = (BookMeta) book.getItemMeta();
        if (meta != null) {
            meta.setTitle(GAME_BOOK_TAG);
            meta.setDisplayName(color.getChatColor() + "" + ChatColor.BOLD + "Dagboek - " + p.getName());
            meta.setLore(List.of(
                    ChatColor.GRAY + "Maak aantekeningen over verdachten en gebeurtenissen.",
                    ChatColor.DARK_GRAY + GAME_BOOK_TAG
            ));
            book.setItemMeta(meta);
        }
        return book;
    }

    private boolean isGameArmorItem(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return false;
        ItemMeta meta = item.getItemMeta();
        if (meta.hasLore() && meta.getLore() != null) {
            for (String line : meta.getLore()) {
                if (ChatColor.stripColor(line).equals(GAME_ARMOR_TAG)) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean isGameDiaryBook(ItemStack item) {
        if (item == null || item.getType() != Material.WRITABLE_BOOK || !item.hasItemMeta()) return false;
        ItemMeta meta = item.getItemMeta();
        if (meta.hasLore() && meta.getLore() != null) {
            for (String line : meta.getLore()) {
                if (ChatColor.stripColor(line).equals(GAME_BOOK_TAG)) {
                    return true;
                }
            }
        }
        if (meta.hasDisplayName() && ChatColor.stripColor(meta.getDisplayName()).startsWith("Dagboek - ")) {
            return true;
        }
        return false;
    }

    private void giveGameGearToPlayer(Player p, PlayerColor color) {
        PlayerInventory inv = p.getInventory();
        inv.setHelmet(createColoredLeatherPiece(Material.LEATHER_HELMET, color, "Helm"));
        inv.setChestplate(createColoredLeatherPiece(Material.LEATHER_CHESTPLATE, color, "Borstplaat"));
        inv.setLeggings(createColoredLeatherPiece(Material.LEATHER_LEGGINGS, color, "Broek"));
        inv.setBoots(createColoredLeatherPiece(Material.LEATHER_BOOTS, color, "Laarzen"));
        inv.addItem(createPlayerDiaryBook(p, color));
    }

    private void removeGameGearFromPlayer(Player p) {
        PlayerInventory inv = p.getInventory();
        if (isGameArmorItem(inv.getHelmet())) inv.setHelmet(null);
        if (isGameArmorItem(inv.getChestplate())) inv.setChestplate(null);
        if (isGameArmorItem(inv.getLeggings())) inv.setLeggings(null);
        if (isGameArmorItem(inv.getBoots())) inv.setBoots(null);

        ItemStack[] contents = inv.getContents();
        for (int i = 0; i < contents.length; i++) {
            ItemStack stack = contents[i];
            if (isGameArmorItem(stack) || isGameDiaryBook(stack)) {
                inv.setItem(i, null);
            }
        }
    }

    private void refreshPlayerHud(Player p) {
        if (p == null || !p.isOnline()) return;
        UUID id = p.getUniqueId();
        PlayerColor color = playerColors.get(id);
        Role role = playerRoles.get(id);

        if (!gameActive) {
            p.setPlayerListHeaderFooter(ChatColor.AQUA + "" + ChatColor.BOLD + "STAFF VS WOLVEN", "");
            return;
        }

        ChatColor c = color != null ? color.getChatColor() : ChatColor.AQUA;
        String colorName = color != null ? color.getDisplayName() : "Geen";
        String roleName = role != null ? role.getTeam().getColor() + role.getName() : ChatColor.GRAY + "Geen";

        // TAB alleen vullen met doelwit of woord als die er daadwerkelijk is
        List<String> tabLines = new ArrayList<>();
        if (role == Role.KILLER && killerTargets.containsKey(id)) {
            tabLines.add(ChatColor.GOLD + "Doelwit: " + ChatColor.WHITE + getNameSafe(killerTargets.get(id)));
        }
        if (role == Role.PRAATWOLF && praatwolfWords.containsKey(id)) {
            tabLines.add(ChatColor.RED + "Woord: " + ChatColor.WHITE + praatwolfWords.get(id));
        }

        if (tabLines.isEmpty()) {
            p.setPlayerListHeaderFooter("", "");
        } else {
            p.setPlayerListHeaderFooter(String.join("\n", tabLines), "");
        }

        // Sidebar scoreboard aan de rechterkant van het scherm
        Scoreboard board = playerScoreboards.computeIfAbsent(id, k -> Bukkit.getScoreboardManager().getNewScoreboard());
        Objective obj = board.getObjective("ww_sidebar");
        if (obj == null) {
            obj = board.registerNewObjective("ww_sidebar", "dummy", ChatColor.AQUA + "" + ChatColor.BOLD + "STAFF VS WOLVEN");
            obj.setDisplaySlot(DisplaySlot.SIDEBAR);
        }

        for (String entry : new HashSet<>(board.getEntries())) {
            board.resetScores(entry);
        }

        obj.getScore(ChatColor.WHITE + "Kleur: " + c + colorName).setScore(3);
        obj.getScore(ChatColor.WHITE + "Rol: " + roleName).setScore(2);
        obj.getScore(ChatColor.GRAY + "Dag " + dayCounter + " - " + currentStage.getLabel()).setScore(1);

        p.setScoreboard(board);
    }

    private void refreshAllHuds() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            refreshPlayerHud(p);
        }
    }

    private void clearAllGameItemsAndScoreboards() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            removeGameGearFromPlayer(p);
            p.setPlayerListHeaderFooter("", "");
            if (Bukkit.getScoreboardManager() != null) {
                p.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
            }
        }
        playerScoreboards.clear();
    }

    private void adminHealAndRestorePlayer(Player admin, UUID targetId) {
        eliminatedPlayers.remove(targetId);
        nightKilledPlayers.remove(targetId);
        sabotagedPlayers.remove(targetId);
        alivePlayers.add(targetId);

        Player target = Bukkit.getPlayer(targetId);
        if (target != null) {
            target.setGameMode(GameMode.SURVIVAL);
            target.setHealth(20.0);
            target.setFoodLevel(20);
            if (currentStage == Stage.NACHT) {
                playSuspenseNightSound(target);
            }
            refreshPlayerHud(target);
            target.sendMessage(ChatColor.GREEN + "Een admin heeft jou volledig geheald en hersteld!");
        }
        admin.sendMessage(ChatColor.AQUA + "[ADMIN] " + getNameSafe(targetId) + " is volledig geheald & hersteld.");
    }

    private void adminHealAllPlayers(Player admin) {
        for (UUID id : new HashSet<>(playerColors.keySet())) {
            adminHealAndRestorePlayer(admin, id);
        }
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (!playerColors.containsKey(online.getUniqueId())) {
                online.setGameMode(GameMode.SURVIVAL);
                online.setHealth(20.0);
                online.setFoodLevel(20);
            }
        }
        admin.sendMessage(ChatColor.GREEN + "[ADMIN] Alle spelers zijn geheald & hersteld!");
    }

    private void setupNightBewakerTraps() {
        bewakerTrapTargets.clear();
        for (UUID bewakerId : alivePlayers) {
            if (playerRoles.get(bewakerId) != Role.BEWAKER) continue;

            List<UUID> candidates = new ArrayList<>();
            for (UUID candidateId : alivePlayers) {
                if (!candidateId.equals(bewakerId)) {
                    candidates.add(candidateId);
                }
            }
            if (candidates.isEmpty()) continue;

            UUID randomTargetId = candidates.get(random.nextInt(candidates.size()));
            bewakerTrapTargets.put(bewakerId, randomTargetId);

            Player bewaker = Bukkit.getPlayer(bewakerId);
            if (bewaker != null && !isPlayerEliminatedOrDead(bewaker)) {
                bewaker.sendMessage(ChatColor.AQUA + "[BEWAKER] Je hebt vannacht automatisch een val gezet bij het huis van "
                        + ChatColor.WHITE + getNameSafe(randomTargetId) + ChatColor.AQUA + ". Gebruik /ww val <naam> om een ander doelwit te bewaken.");
            }
        }
    }

    private boolean triggerBewakerTrapIfPresent(Player wolf, UUID targetId) {
        UUID triggeredBewakerId = null;
        for (Map.Entry<UUID, UUID> entry : bewakerTrapTargets.entrySet()) {
            if (entry.getValue().equals(targetId) && alivePlayers.contains(entry.getKey())) {
                triggeredBewakerId = entry.getKey();
                break;
            }
        }

        if (triggeredBewakerId == null) {
            return false;
        }

        bewakerTrapTargets.remove(triggeredBewakerId);

        String targetName = getNameSafe(targetId);
        String wolfName = wolf.getName();

        Player bewaker = Bukkit.getPlayer(triggeredBewakerId);
        if (bewaker != null) {
            bewaker.sendMessage(ChatColor.GREEN + "[BEWAKER] Jouw val bij het huis van " + targetName
                    + " is afgegaan! Weerwolf " + wolfName + " is uitgeschakeld en het wordt dag.");
        }

        wolf.sendMessage(ChatColor.DARK_RED + "Je liep in de val van de Bewaker bij het huis van " + targetName + "!");
        eliminatePlayer(wolf.getUniqueId(), "In de val gelopen van de Bewaker bij " + targetName, false);

        if (gameActive && currentStage == Stage.NACHT) {
            stopCycleTask();
            sendAliveMessage(ChatColor.GOLD + "Een val van de Bewaker is afgegaan! De nacht breekt direct af en het wordt dag.");
            switchToDayChatting();
        }
        return true;
    }

    private void performNightKill(Player wolf, Player target) {
        UUID targetId = target.getUniqueId();
        Role targetRole = playerRoles.get(targetId);

        if (protectedPlayers.remove(targetId)) {
            if (wolf != null) {
                wolf.sendMessage(ChatColor.AQUA + target.getName() + " was beschermd door de Builder! De aanval is tegengehouden.");
            }
            target.sendMessage(ChatColor.AQUA + "De Builder heeft een nachtelijke aanval op jou tegengehouden!");
            return;
        }

        // Creeper ontploft als een weerwolf hem killt -> weerwolf gaat ook dood
        if (targetRole == Role.CREEPER && wolf != null) {
            Location loc = target.getLocation();
            World world = loc.getWorld();
            if (world != null) {
                world.createExplosion(loc, 0.0F, false, false);
            }

            nightKilledPlayers.add(targetId);
            target.setGameMode(GameMode.SPECTATOR);
            target.stopSound(Sound.MUSIC_DISC_5);
            target.stopSound(Sound.AMBIENT_CAVE);
            target.sendMessage(ChatColor.RED + "Je bent een Creeper! Je ontploft en neemt weerwolf " + wolf.getName() + " mee in je dood.");

            wolf.sendMessage(ChatColor.DARK_RED + "Je hebt een Creeper vermoord! Hij ontploft en jij gaat ook dood!");
            eliminatePlayer(wolf.getUniqueId(), "Omgekomen door ontploffende Creeper (" + target.getName() + ")", false);
            return;
        }

        nightKilledPlayers.add(targetId);
        target.setGameMode(GameMode.SPECTATOR);
        target.stopSound(Sound.MUSIC_DISC_5);
        target.stopSound(Sound.AMBIENT_CAVE);
        target.sendMessage(ChatColor.GRAY + "Je bent in de nacht stil uitgeschakeld.");
        if (wolf != null) {
            wolf.sendMessage(ChatColor.AQUA + "Je hebt " + target.getName() + " stiekem vermoord (nu in spectator).");
        }
    }

    private void applyNightMusic() {
        for (UUID id : alivePlayers) {
            Player p = Bukkit.getPlayer(id);
            if (p == null || isPlayerEliminatedOrDead(p)) continue;
            playSuspenseNightSound(p);
        }
    }

    private void playSuspenseNightSound(Player p) {
        if (p == null || isPlayerEliminatedOrDead(p)) return;
        p.stopSound(Sound.MUSIC_DISC_5);
        p.playSound(p.getLocation(), Sound.MUSIC_DISC_5, 0.7f, 1.0f);
        p.playSound(p.getLocation(), Sound.AMBIENT_CAVE, 0.6f, 0.85f);
    }

    private void clearNightMusic() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.stopSound(Sound.MUSIC_DISC_5);
            p.stopSound(Sound.AMBIENT_CAVE);
        }
    }

    private boolean isPlayerEliminatedOrDead(Player p) {
        if (p == null) return true;
        if (!gameActive) return false;
        UUID id = p.getUniqueId();
        return !alivePlayers.contains(id) || nightKilledPlayers.contains(id) || p.getGameMode() == GameMode.SPECTATOR;
    }

    private void sendAliveMessage(String message) {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!isPlayerEliminatedOrDead(p)) {
                p.sendMessage(message);
            }
        }
    }

    private void sendActionBarToAlive(String message) {
        TextComponent component = new TextComponent(message);
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!isPlayerEliminatedOrDead(p)) {
                p.spigot().sendMessage(ChatMessageType.ACTION_BAR, component);
            }
        }
    }

    private void showTitleAndActionBarToAlive(String title, String subtitle, String actionBarText) {
        TextComponent actionComponent = new TextComponent(actionBarText);
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!isPlayerEliminatedOrDead(p)) {
                p.sendTitle(title, subtitle, 10, 60, 10);
                p.spigot().sendMessage(ChatMessageType.ACTION_BAR, actionComponent);
            }
        }
    }

    private void setNameTagsHidden(boolean hidden) {
        Scoreboard mainBoard = Bukkit.getScoreboardManager() != null
                ? Bukkit.getScoreboardManager().getMainScoreboard()
                : null;
        if (mainBoard == null) return;

        String teamName = "ww_nametag_control";
        Team team = mainBoard.getTeam(teamName);
        if (team == null) {
            team = mainBoard.registerNewTeam(teamName);
        }

        team.setOption(Team.Option.NAME_TAG_VISIBILITY,
                hidden ? Team.OptionStatus.NEVER : Team.OptionStatus.ALWAYS);

        for (Player p : Bukkit.getOnlinePlayers()) {
            if (hidden) {
                if (!team.hasEntry(p.getName())) {
                    team.addEntry(p.getName());
                }
            } else {
                if (team.hasEntry(p.getName())) {
                    team.removeEntry(p.getName());
                }
            }
        }
    }

    private void applyLuckPermsColor(Player player, PlayerColor color) {
        String cmd = "lp user " + player.getName() + " parent add " + color.getLpGroup();
        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
    }

    private void removeLuckPermsColor(UUID playerId, PlayerColor color) {
        String name = Bukkit.getOfflinePlayer(playerId).getName();
        if (name != null && color != null) {
            String cmd = "lp user " + name + " parent remove " + color.getLpGroup();
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
        }
    }

    private void removeAllLuckPermsColors() {
        for (Map.Entry<UUID, PlayerColor> entry : playerColors.entrySet()) {
            removeLuckPermsColor(entry.getKey(), entry.getValue());
        }
    }

    private String getNameSafe(UUID uuid) {
        Player online = Bukkit.getPlayer(uuid);
        if (online != null) return online.getName();
        String offlineName = Bukkit.getOfflinePlayer(uuid).getName();
        return offlineName != null ? offlineName : "Speler";
    }

    private void sendPublicCommandsOverview(Player p) {
        p.sendMessage(ChatColor.AQUA + "=== STAFF VS WOLVEN - Commando's ===");
        p.sendMessage(ChatColor.AQUA + "/ww " + ChatColor.WHITE + "- Bekijk alle commando's");
        p.sendMessage(ChatColor.AQUA + "/ww menu " + ChatColor.WHITE + "- Open het hoofdmenu");
        p.sendMessage(ChatColor.AQUA + "/ww admin " + ChatColor.WHITE + "- Open het Admin Control Panel");
        p.sendMessage(ChatColor.AQUA + "/ww spelers " + ChatColor.WHITE + "- Bekijk deelnemers en hun kleur");
        p.sendMessage(ChatColor.AQUA + "/ww start " + ChatColor.WHITE + "- Start een potje met rollen, kleuren, armour & dagboek");
        p.sendMessage(ChatColor.AQUA + "/ww stop " + ChatColor.WHITE + "- Stop het actieve potje");
        p.sendMessage(ChatColor.AQUA + "/ww stem <speler> " + ChatColor.WHITE + "- Breng tijdens de stemfase je stem uit");
        p.sendMessage(ChatColor.AQUA + "/ww skip " + ChatColor.WHITE + "- Sla je stem over");
        p.sendMessage(ChatColor.AQUA + "/ww kill [naam] " + ChatColor.GRAY + "(Weerwolven 's nachts - open huizen-menu / teleporteer of kill <naam>)");
        p.sendMessage(ChatColor.AQUA + "/ww vermoord <naam> " + ChatColor.GRAY + "(Weerwolven 's nachts - open bevestigingsmenu JA/NEE)");
        p.sendMessage(ChatColor.AQUA + "/ww val <naam> " + ChatColor.GRAY + "(Bewaker 's nachts - bewaak een speler met een val)");
        p.sendMessage(ChatColor.AQUA + "/ww genees <speler> " + ChatColor.GRAY + "(Dokter - 1x per spel)");
        p.sendMessage(ChatColor.AQUA + "/ww raaf <speler> " + ChatColor.GRAY + "(Raaf)");
        p.sendMessage(ChatColor.AQUA + "/ww oma <speler> " + ChatColor.GRAY + "(Oma)");
        p.sendMessage(ChatColor.AQUA + "/ww bouw <speler> " + ChatColor.GRAY + "(Builder - 1x per spel)");
        p.sendMessage(ChatColor.AQUA + "/ww bijt <speler> " + ChatColor.GRAY + "(Opperwolf - 1x per spel)");
        p.sendMessage(ChatColor.AQUA + "/ww saboteer <speler> " + ChatColor.GRAY + "(Saboteur - niet praten & niet stemmen)");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage(ChatColor.RED + "Alleen spelers kunnen dit commando gebruiken.");
            return true;
        }

        if (args.length == 0) {
            sendPublicCommandsOverview(p);
            return true;
        }

        String sub = args[0].toLowerCase();

        switch (sub) {
            case "help", "menu", "gui" -> {
                openMainGUI(p);
                return true;
            }
            case "spelers", "deelnemers" -> {
                openPlayersGUI(p);
                return true;
            }
            case "admin" -> {
                if (!isAdmin(p)) {
                    p.sendMessage(ChatColor.RED + "Geen toegang.");
                    return true;
                }
                openAdminControlPanel(p);
                return true;
            }
            case "start" -> {
                startGame(p);
                return true;
            }
            case "stop" -> {
                if (!gameActive) {
                    p.sendMessage(ChatColor.RED + "Er is nu geen actief potje.");
                    return true;
                }
                endGame(ChatColor.AQUA + "Het potje STAFF VS WOLVEN is gestopt door " + p.getName() + ".");
                return true;
            }
            case "val" -> {
                if (!gameActive || currentStage != Stage.NACHT) {
                    p.sendMessage(ChatColor.RED + "Je kunt /ww val alleen in de nacht gebruiken.");
                    return true;
                }
                if (!hasRole(p, Role.BEWAKER) || isPlayerEliminatedOrDead(p)) {
                    p.sendMessage(ChatColor.RED + "Alleen de Bewaker kan /ww val gebruiken.");
                    return true;
                }
                if (args.length < 2) {
                    p.sendMessage(ChatColor.AQUA + "Gebruik: /ww val <naam>");
                    return true;
                }
                Player target = Bukkit.getPlayer(args[1]);
                if (target == null || !alivePlayers.contains(target.getUniqueId()) || nightKilledPlayers.contains(target.getUniqueId())) {
                    p.sendMessage(ChatColor.RED + "Ongeldige of niet-levende speler.");
                    return true;
                }
                if (target.getUniqueId().equals(p.getUniqueId())) {
                    p.sendMessage(ChatColor.RED + "Je kunt geen val bij je eigen huis plaatsen.");
                    return true;
                }
                bewakerTrapTargets.put(p.getUniqueId(), target.getUniqueId());
                p.sendMessage(ChatColor.AQUA + "Je hebt " + target.getName() + " bewaakt door een val bij dat huis te plaatsen!");
                return true;
            }
            case "kill" -> {
                if (!gameActive || currentStage != Stage.NACHT) {
                    p.sendMessage(ChatColor.RED + "Je kunt /ww kill alleen in de nacht gebruiken.");
                    return true;
                }
                Role r = playerRoles.get(p.getUniqueId());
                if (!isWolfRole(r) || isPlayerEliminatedOrDead(p)) {
                    p.sendMessage(ChatColor.RED + "Alleen levende weerwolven kunnen /ww kill gebruiken.");
                    return true;
                }
                if (args.length >= 2) {
                    Player target = Bukkit.getPlayer(args[1]);
                    if (target == null || !alivePlayers.contains(target.getUniqueId()) || nightKilledPlayers.contains(target.getUniqueId())) {
                        p.sendMessage(ChatColor.RED + "Ongeldige of niet-levende speler.");
                        return true;
                    }
                    if (target.getUniqueId().equals(p.getUniqueId())) {
                        p.sendMessage(ChatColor.RED + "Je kunt jezelf niet aanvallen.");
                        return true;
                    }
                    if (triggerBewakerTrapIfPresent(p, target.getUniqueId())) {
                        return true;
                    }
                    pendingMurderConfirm.put(p.getUniqueId(), target.getUniqueId());
                    openMurderConfirmGUI(p, target);
                    return true;
                }
                openWolfKillTargetGUI(p);
                return true;
            }
            case "vermoord" -> {
                if (!gameActive || currentStage != Stage.NACHT) {
                    p.sendMessage(ChatColor.RED + "Je kunt /ww vermoord alleen in de nacht gebruiken.");
                    return true;
                }
                Role r = playerRoles.get(p.getUniqueId());
                if (!isWolfRole(r) || isPlayerEliminatedOrDead(p)) {
                    p.sendMessage(ChatColor.RED + "Alleen levende weerwolven kunnen /ww vermoord gebruiken.");
                    return true;
                }
                if (args.length < 2) {
                    p.sendMessage(ChatColor.AQUA + "Gebruik: /ww vermoord <naam>");
                    return true;
                }
                Player target = Bukkit.getPlayer(args[1]);
                if (target == null || !alivePlayers.contains(target.getUniqueId()) || nightKilledPlayers.contains(target.getUniqueId())) {
                    p.sendMessage(ChatColor.RED + "Ongeldige of niet-levende speler.");
                    return true;
                }
                if (target.getUniqueId().equals(p.getUniqueId())) {
                    p.sendMessage(ChatColor.RED + "Je kunt jezelf niet vermoorden.");
                    return true;
                }
                if (triggerBewakerTrapIfPresent(p, target.getUniqueId())) {
                    return true;
                }
                pendingMurderConfirm.put(p.getUniqueId(), target.getUniqueId());
                openMurderConfirmGUI(p, target);
                return true;
            }
            case "stem" -> {
                if (!checkCanVote(p)) return true;
                if (args.length < 2) {
                    p.sendMessage(ChatColor.AQUA + "Gebruik: /ww stem <speler>");
                    return true;
                }
                Player target = Bukkit.getPlayer(args[1]);
                if (target == null || !alivePlayers.contains(target.getUniqueId())) {
                    p.sendMessage(ChatColor.RED + "Ongeldige speler.");
                    return true;
                }
                skippedVotes.remove(p.getUniqueId());
                votes.put(p.getUniqueId(), target.getUniqueId());
                giveVoteBook(p, target.getName());
                p.sendMessage(ChatColor.AQUA + "Je stem op " + target.getName() + " is verwerkt.");
                checkAllVotesInEarly();
                return true;
            }
            case "skip" -> {
                if (!checkCanVote(p)) return true;
                votes.remove(p.getUniqueId());
                skippedVotes.add(p.getUniqueId());
                giveVoteBook(p, "Skip (Geen stem)");
                p.sendMessage(ChatColor.AQUA + "Je hebt je stem overgeslagen.");
                checkAllVotesInEarly();
                return true;
            }
            case "genees" -> {
                if (!hasRole(p, Role.DOKTER)) {
                    p.sendMessage(ChatColor.RED + "Alleen de Dokter kan /ww genees gebruiken.");
                    return true;
                }
                if (doctorUsed.contains(p.getUniqueId())) {
                    p.sendMessage(ChatColor.RED + "Je kunt de Dokter-actie maar 1x per spel gebruiken! Je hebt deze al gebruikt.");
                    return true;
                }
                Player target = getTargetPlayer(p, args);
                if (target == null) {
                    p.sendMessage(ChatColor.AQUA + "Gebruik: /ww genees <speler>");
                    return true;
                }
                UUID targetId = target.getUniqueId();
                boolean wasNightKilled = nightKilledPlayers.remove(targetId);
                boolean wasEliminated = eliminatedPlayers.remove(targetId);
                if (!wasNightKilled && !wasEliminated && alivePlayers.contains(targetId)) {
                    p.sendMessage(ChatColor.RED + target.getName() + " is niet uitgeschakeld en hoeft niet te worden genezen.");
                    return true;
                }
                doctorUsed.add(p.getUniqueId());
                revivePlayer(target);
                p.sendMessage(ChatColor.AQUA + target.getName() + " is genezen! (Je 1x-per-spel Dokter-actie is nu verbruikt.)");
                return true;
            }
            case "raaf" -> {
                if (!hasRole(p, Role.RAAF)) return true;
                Player target = getTargetPlayer(p, args);
                if (target == null) return true;
                extraVotes.put(target.getUniqueId(), extraVotes.getOrDefault(target.getUniqueId(), 0) + 2);
                p.sendMessage(ChatColor.AQUA + target.getName() + " krijgt +2 stemmen tegen.");
                return true;
            }
            case "oma" -> {
                if (!hasRole(p, Role.OMA)) return true;
                Player target = getTargetPlayer(p, args);
                if (target == null) return true;
                Role targetRole = playerRoles.get(target.getUniqueId());
                if (targetRole != null && targetRole.getTeam() == TeamType.SLECHT) {
                    p.sendMessage(ChatColor.RED + "Je hebt " + target.getName() + " bezocht en het bleek een weerwolf! Je gaat direct dood.");
                    eliminatePlayer(p.getUniqueId(), "Oma bezocht een weerwolf (" + target.getName() + ")", false);
                } else {
                    p.sendMessage(ChatColor.AQUA + "Je hebt " + target.getName() + " gekozen. Loop nu echt naar dat huis toe! (Geen weerwolf, je blijft veilig.)");
                }
                return true;
            }
            case "bouw" -> {
                if (!hasRole(p, Role.BUILDER)) return true;
                if (builderUsed.contains(p.getUniqueId())) {
                    p.sendMessage(ChatColor.RED + "Je kunt de Builder-actie maar 1x per spel gebruiken! Je hebt deze al gebruikt.");
                    return true;
                }
                Player target = args.length >= 2 ? Bukkit.getPlayer(args[1]) : p;
                if (target == null) return true;
                builderUsed.add(p.getUniqueId());
                protectedPlayers.add(target.getUniqueId());
                p.sendMessage(ChatColor.AQUA + "Bescherming gebouwd voor " + target.getName() + " tegen 1 aanval. (Je 1x-per-spel Builder-actie is nu verbruikt.)");
                return true;
            }
            case "bijt" -> {
                if (!hasRole(p, Role.OPPERWOLF)) return true;
                if (opperwolfUsed.contains(p.getUniqueId())) {
                    p.sendMessage(ChatColor.RED + "Je kunt de Opperwolf-beet maar 1x per spel gebruiken! Je hebt deze al gebruikt.");
                    return true;
                }
                Player target = getTargetPlayer(p, args);
                if (target == null) return true;
                opperwolfUsed.add(p.getUniqueId());
                playerRoles.put(target.getUniqueId(), Role.WEERWOLF);
                refreshPlayerHud(target);
                target.sendMessage(ChatColor.AQUA + "De Opperwolf heeft je gebeten! Je bent nu een Weerwolf.");
                p.sendMessage(ChatColor.AQUA + target.getName() + " bekeerd tot Weerwolf. (Je 1x-per-spel beet is nu verbruikt.)");
                return true;
            }
            case "saboteer" -> {
                if (!hasRole(p, Role.SABOTEUR)) return true;
                Player target = getTargetPlayer(p, args);
                if (target == null) return true;
                sabotagedPlayers.add(target.getUniqueId());
                p.sendMessage(ChatColor.AQUA + target.getName() + " is gesaboteerd en kan niet praten en niet stemmen.");
                target.sendMessage(ChatColor.RED + "Je bent gesaboteerd door de Saboteur: je mag deze ronde niet praten en niet stemmen.");
                return true;
            }
            default -> {
                p.sendMessage(ChatColor.RED + "Onbekend commando. Typ /ww voor alle commando's.");
                return true;
            }
        }
    }

    private boolean checkCanVote(Player p) {
        if (!gameActive || currentStage != Stage.DAG_STEMMEN) {
            p.sendMessage(ChatColor.RED + "Stemmen met /ww stem of /ww skip kan alleen tijdens de stemfase van de dag.");
            return false;
        }
        if (isPlayerEliminatedOrDead(p)) {
            p.sendMessage(ChatColor.GRAY + "Je bent uitgeschakeld en kunt niet meer stemmen.");
            return false;
        }
        if (sabotagedPlayers.contains(p.getUniqueId())) {
            p.sendMessage(ChatColor.RED + "Je bent gesaboteerd door de Saboteur en mag deze ronde niet stemmen!");
            return false;
        }
        return true;
    }

    private boolean hasRole(Player p, Role expected) {
        if (!gameActive) return false;
        return playerRoles.get(p.getUniqueId()) == expected;
    }

    private Player getTargetPlayer(Player sender, String[] args) {
        if (args.length < 2) return null;
        return Bukkit.getPlayer(args[1]);
    }

    private List<Role> buildRolePool(int playerCount) {
        List<Role> wolvesChosen = new ArrayList<>();
        List<Role> regularWolves = new ArrayList<>(List.of(Role.WEERWOLF, Role.PRAATWOLF));
        Collections.shuffle(regularWolves, random);

        if (playerCount <= 6) {
            List<Role> singleWolfOptions = new ArrayList<>(List.of(Role.WEERWOLF, Role.PRAATWOLF, Role.OPPERWOLF));
            wolvesChosen.add(singleWolfOptions.get(random.nextInt(singleWolfOptions.size())));
        } else {
            if (random.nextBoolean()) {
                wolvesChosen.add(Role.OPPERWOLF);
            } else {
                wolvesChosen.add(regularWolves.get(0));
                wolvesChosen.add(regularWolves.get(1));
            }
        }

        int neutralCount = (playerCount <= 6) ? random.nextInt(2) : (1 + random.nextInt(2));
        List<Role> neutralsAvailable = new ArrayList<>(List.of(Role.NAR, Role.CREEPER, Role.KILLER, Role.SABOTEUR));

        List<Role> goodsAvailable = new ArrayList<>(List.of(
                Role.DORPELING, Role.DOKTER, Role.BURGEMEESTER, Role.RAAF, Role.OMA, Role.BUILDER
        ));
        if (playerCount >= MIN_PLAYERS_FOR_BEWAKER) {
            goodsAvailable.add(Role.BEWAKER);
        }

        Collections.shuffle(neutralsAvailable, random);
        Collections.shuffle(goodsAvailable, random);

        List<Role> pool = new ArrayList<>(wolvesChosen);
        for (int i = 0; i < neutralCount && pool.size() < playerCount; i++) {
            pool.add(neutralsAvailable.get(i % neutralsAvailable.size()));
        }
        while (pool.size() < playerCount) {
            pool.add(goodsAvailable.get(pool.size() % goodsAvailable.size()));
        }

        Collections.shuffle(pool, random);
        return pool;
    }

    private void assignKillerTargets(List<Player> players) {
        killerTargets.clear();
        if (players.size() < 2) return;

        for (Player p : players) {
            if (playerRoles.get(p.getUniqueId()) == Role.KILLER) {
                List<Player> candidates = new ArrayList<>();
                for (Player other : players) {
                    if (!other.getUniqueId().equals(p.getUniqueId())) {
                        candidates.add(other);
                    }
                }
                if (!candidates.isEmpty()) {
                    Player chosenTarget = candidates.get(random.nextInt(candidates.size()));
                    killerTargets.put(p.getUniqueId(), chosenTarget.getUniqueId());
                    refreshPlayerHud(p);
                    p.sendMessage(ChatColor.GOLD + "[KILLER DOELWIT] Jouw doelwit is " + ChatColor.WHITE + ChatColor.BOLD
                            + chosenTarget.getName() + ChatColor.GOLD + ". Je wint direct als deze speler wordt weggestemd!");
                }
            }
        }
    }

    private void sendOncePerGameReminderIfApplicable(Player p, Role role) {
        if (role == Role.DOKTER) {
            p.sendMessage(ChatColor.AQUA + "Let op: je kunt je Dokter-actie (/ww genees) maar 1x in het hele spel gebruiken.");
        } else if (role == Role.BUILDER) {
            p.sendMessage(ChatColor.AQUA + "Let op: je kunt je Builder-actie (/ww bouw) maar 1x in het hele spel gebruiken.");
        } else if (role == Role.OPPERWOLF) {
            p.sendMessage(ChatColor.AQUA + "Let op: je kunt je Opperwolf-beet (/ww bijt) maar 1x in het hele spel gebruiken.");
        }
    }

    private void startGame(Player starter) {
        List<Player> online = new ArrayList<>(Bukkit.getOnlinePlayers());
        if (online.isEmpty()) return;

        clearNightMusic();
        setNameTagsHidden(false);
        removeAllLuckPermsColors();
        clearAllGameItemsAndScoreboards();
        stopCycleTask();
        cancelScheduledTasks();

        gameActive = true;
        timerPaused = false;
        globalChatMuted = false;
        dayCounter = 1;
        accusedPlayerId = null;
        accusedDisplayName = null;

        playerRoles.clear();
        playerColors.clear();
        alivePlayers.clear();
        eliminatedPlayers.clear();
        votes.clear();
        skippedVotes.clear();
        sabotagedPlayers.clear();
        killerTargets.clear();
        praatwolfWords.clear();
        doctorUsed.clear();
        builderUsed.clear();
        opperwolfUsed.clear();
        extraVotes.clear();
        protectedPlayers.clear();
        bewakerTrapTargets.clear();
        verdictVotes.clear();
        nightKilledPlayers.clear();
        pendingMurderConfirm.clear();

        Collections.shuffle(online, random);
        List<Role> assignedRoles = buildRolePool(online.size());
        List<PlayerColor> colorPool = new ArrayList<>(Arrays.asList(PlayerColor.values()));
        Collections.shuffle(colorPool, random);

        for (int i = 0; i < online.size(); i++) {
            Player p = online.get(i);
            Role role = assignedRoles.get(i);
            PlayerColor color = colorPool.get(i % colorPool.size());

            playerRoles.put(p.getUniqueId(), role);
            playerColors.put(p.getUniqueId(), color);
            alivePlayers.add(p.getUniqueId());
            p.setGameMode(GameMode.SURVIVAL);

            applyLuckPermsColor(p, color);
            giveGameGearToPlayer(p, color);
            refreshPlayerHud(p);

            p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.0f);

            // Grote rol-titel + team-subtitel direct in beeld
            p.sendTitle(
                    role.getTeam().getColor() + "" + ChatColor.BOLD + role.getName().toUpperCase(),
                    role.getTeam().getColor() + "" + ChatColor.BOLD + role.getTeam().getLabel().toUpperCase(),
                    10, 80, 15
            );

            p.sendMessage(ChatColor.AQUA + "=== STAFF VS WOLVEN ===");
            p.sendMessage(ChatColor.AQUA + "Jouw rol: " + role.getTeam().getColor() + role.getName()
                    + ChatColor.GRAY + " (" + role.getTeam().getLabel() + ")");
            p.sendMessage(ChatColor.AQUA + "Jouw kleur: " + color.getChatColor() + color.getDisplayName()
                    + ChatColor.GRAY + " (LuckPerms rank: " + color.getLpGroup() + ")");
            p.sendMessage(ChatColor.GRAY + role.getDescription());
            p.sendMessage(ChatColor.AQUA + "Je hebt een gekleurde leather armour set en een dagboek gekregen voor je aantekeningen.");
            if (isWolfRole(role)) {
                p.sendMessage(ChatColor.RED + "[WOLVEN] Gebruik /ww kill om naar een huis te teleporteren en /ww vermoord <naam> om te killen.");
            }
        }

        runLater(60L, () -> {
            if (!gameActive) return;
            for (Player p : Bukkit.getOnlinePlayers()) {
                Role role = playerRoles.get(p.getUniqueId());
                if (role != null) {
                    sendOncePerGameReminderIfApplicable(p, role);
                }
            }
            assignKillerTargets(online);
        });

        runLater(120L, () -> {
            if (!gameActive) return;
            sendAliveMessage(ChatColor.AQUA + "STAFF VS WOLVEN is gestart! Alle rollen en kleuren zijn uitgedeeld.");
            switchToNight();
        });
    }

    private void switchToNight() {
        currentStage = Stage.NACHT;
        secondsLeft = NACHT_SECONDEN;
        sabotagedPlayers.clear();
        votes.clear();
        skippedVotes.clear();
        verdictVotes.clear();
        nightKilledPlayers.clear();
        pendingMurderConfirm.clear();

        setNameTagsHidden(true);

        for (UUID id : alivePlayers) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) {
                p.getWorld().setTime(14000L);
                p.setGameMode(GameMode.SURVIVAL);
            }
        }

        setupNightBewakerTraps();
        applyNightMusic();
        refreshAllHuds();

        sendAliveMessage(ChatColor.AQUA + "=== NACHT " + dayCounter + " (2 min) ===");
        sendAliveMessage(ChatColor.AQUA + "De nacht valt over MineStad en namen boven hoofden zijn verborgen.");
        showTitleAndActionBarToAlive(
                ChatColor.AQUA + "Nacht " + dayCounter,
                ChatColor.WHITE + "2 minuten",
                ChatColor.AQUA + "De nacht valt - namen verborgen"
        );

        for (UUID id : alivePlayers) {
            Role r = playerRoles.get(id);
            Player p = Bukkit.getPlayer(id);
            if (p != null && !isPlayerEliminatedOrDead(p) && isWolfRole(r)) {
                p.sendMessage(ChatColor.RED + "[WOLVEN] Gebruik /ww kill om naar een huis te teleporteren en /ww vermoord <naam> om te killen.");
            }
        }

        startTimer();
    }

    private void switchToReturnHomePhase() {
        currentStage = Stage.TERUG_NAAR_HUIS;
        secondsLeft = TERUG_NAAR_HUIS_SECONDEN;

        for (UUID killedId : new ArrayList<>(nightKilledPlayers)) {
            eliminatePlayer(killedId, "Vermoord in de nacht", false);
        }
        nightKilledPlayers.clear();

        if (!gameActive) return;
        refreshAllHuds();

        sendAliveMessage(ChatColor.AQUA + "Ga terug naar je huis!");
        showTitleAndActionBarToAlive(
                ChatColor.AQUA + "Terug naar huis",
                ChatColor.WHITE + "30 seconden",
                ChatColor.AQUA + "Ga terug naar je huis!"
        );
        startTimer();
    }

    private List<List<UUID>> buildChatGroups(List<UUID> players) {
        List<List<UUID>> groups = new ArrayList<>();
        if (players.isEmpty()) return groups;

        int n = players.size();
        if (n <= 3) {
            groups.add(new ArrayList<>(players));
            return groups;
        }

        int i = 0;
        while (i < n) {
            int remaining = n - i;
            if (remaining == 3 || remaining == 5) {
                groups.add(new ArrayList<>(players.subList(i, i + 3)));
                i += 3;
            } else {
                groups.add(new ArrayList<>(players.subList(i, i + 2)));
                i += 2;
            }
        }
        return groups;
    }

    private void switchToDayChatting() {
        currentStage = Stage.DAG_KLETSEN;
        secondsLeft = DAG_KLETSEN_SECONDEN;
        votes.clear();
        skippedVotes.clear();
        pendingMurderConfirm.clear();
        bewakerTrapTargets.clear();

        clearNightMusic();
        setNameTagsHidden(false);

        for (UUID id : alivePlayers) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) p.getWorld().setTime(1000L);
        }

        refreshAllHuds();

        sendAliveMessage(ChatColor.AQUA + "=== DAG " + dayCounter + " - KLETSEN (1,5 min) ===");
        sendAliveMessage(ChatColor.AQUA + "Het is dag! Ga in groepjes van 2-3 spelers kletsen en zoek samen een bankje op!");
        showTitleAndActionBarToAlive(
                ChatColor.AQUA + "Dag " + dayCounter,
                ChatColor.WHITE + "Kletsen (1,5 min) - zoek een bankje",
                ChatColor.AQUA + "Ga in je groepje kletsen en zoek samen een bankje op!"
        );

        List<UUID> shuffledAlive = new ArrayList<>(alivePlayers);
        Collections.shuffle(shuffledAlive, random);
        List<List<UUID>> groups = buildChatGroups(shuffledAlive);

        for (List<UUID> group : groups) {
            for (UUID memberId : group) {
                Player p = Bukkit.getPlayer(memberId);
                if (p == null || isPlayerEliminatedOrDead(p)) continue;

                List<String> partnerNames = new ArrayList<>();
                for (UUID otherId : group) {
                    if (!otherId.equals(memberId)) {
                        partnerNames.add(getNameSafe(otherId));
                    }
                }

                if (partnerNames.isEmpty()) {
                    p.sendMessage(ChatColor.AQUA + "Zoek een bankje op en loop rond in het dorp!");
                } else {
                    String partnersText = String.join(" en ", partnerNames);
                    p.sendMessage(ChatColor.AQUA + "Ga kletsen met " + ChatColor.WHITE + ChatColor.BOLD + partnersText
                            + ChatColor.AQUA + " en zoek samen een bankje op!");
                }
            }
        }

        startTimer();
    }

    private void switchToDayMeeting() {
        currentStage = Stage.DAG_VERGADEREN;
        secondsLeft = DAG_VERGADEREN_SECONDEN;

        sendAliveMessage(ChatColor.AQUA + "=== DAG " + dayCounter + " - VERGADEREN (1,5 min) ===");
        sendAliveMessage(ChatColor.AQUA + "Ga nu naar het kampvuur om 1,5 minuut te vergaderen met alle spelers.");
        showTitleAndActionBarToAlive(
                ChatColor.AQUA + "Naar het kampvuur",
                ChatColor.WHITE + "Vergaderen (1,5 min)",
                ChatColor.AQUA + "Ga naar het kampvuur om 1,5 minuut te vergaderen"
        );

        for (UUID id : alivePlayers) {
            if (playerRoles.get(id) == Role.PRAATWOLF) {
                Player p = Bukkit.getPlayer(id);
                if (p != null && !isPlayerEliminatedOrDead(p) && !PRAATWOLF_WOORDEN.isEmpty()) {
                    String word = PRAATWOLF_WOORDEN.get(random.nextInt(PRAATWOLF_WOORDEN.size()));
                    praatwolfWords.put(id, word);
                    refreshPlayerHud(p);
                    p.sendMessage(ChatColor.AQUA + "Vergaderfase gestart - gebruik je woord: " + ChatColor.WHITE + ChatColor.BOLD + word);
                }
            }
        }

        refreshAllHuds();
        startTimer();
    }

    private void switchToDayVoting() {
        currentStage = Stage.DAG_STEMMEN;
        secondsLeft = DAG_STEMMEN_SECONDEN;
        votes.clear();
        skippedVotes.clear();
        refreshAllHuds();

        sendAliveMessage(ChatColor.AQUA + "=== DAG " + dayCounter + " - STEMMEN (30s) ===");
        sendAliveMessage(ChatColor.AQUA + "Stem nu bij het kampvuur binnen 30s met /ww stem <naam> of /ww skip.");
        showTitleAndActionBarToAlive(
                ChatColor.AQUA + "Stemmen (30s)",
                ChatColor.WHITE + "Bij het kampvuur",
                ChatColor.AQUA + "Stem nu met /ww stem <naam> of /ww skip"
        );

        startTimer();
    }

    private void checkAllVotesInEarly() {
        if (!gameActive || currentStage != Stage.DAG_STEMMEN) return;
        long eligibleCount = alivePlayers.stream().filter(id -> !sabotagedPlayers.contains(id)).count();
        if (eligibleCount > 0 && (votes.size() + skippedVotes.size()) >= eligibleCount) {
            startBallotWait();
        }
    }

    private void startBallotWait() {
        if (!gameActive) return;
        currentStage = Stage.STEMBUS_WACHT;
        secondsLeft = STEMBUS_WACHT_SECONDEN;
        refreshAllHuds();
        sendAliveMessage(ChatColor.AQUA + "Doe nu je stem in de stembussen (15s wachten)!");
        showTitleAndActionBarToAlive(
                ChatColor.AQUA + "Stembussen (15s)",
                ChatColor.WHITE + "Stemmen inwerpen",
                ChatColor.AQUA + "Doe je stem in de stembussen - 15 seconden"
        );
        startTimer();
    }

    private void finishBallotWaitAndEnterCourt() {
        if (!gameActive) return;

        Map<UUID, Integer> tally = new HashMap<>();
        for (Map.Entry<UUID, UUID> entry : votes.entrySet()) {
            int weight = (playerRoles.get(entry.getKey()) == Role.BURGEMEESTER) ? 2 : 1;
            tally.put(entry.getValue(), tally.getOrDefault(entry.getValue(), 0) + weight);
        }

        for (Map.Entry<UUID, Integer> extra : extraVotes.entrySet()) {
            if (alivePlayers.contains(extra.getKey())) {
                tally.put(extra.getKey(), tally.getOrDefault(extra.getKey(), 0) + extra.getValue());
            }
        }
        extraVotes.clear();

        int highestVotes = 0;
        List<UUID> topCandidates = new ArrayList<>();
        for (Map.Entry<UUID, Integer> entry : tally.entrySet()) {
            if (entry.getValue() > highestVotes) {
                highestVotes = entry.getValue();
                topCandidates.clear();
                topCandidates.add(entry.getKey());
            } else if (entry.getValue() == highestVotes && entry.getValue() > 0) {
                topCandidates.add(entry.getKey());
            }
        }

        if (topCandidates.isEmpty()) {
            sendAliveMessage(ChatColor.AQUA + "Niemand heeft stemmen gekregen. Terug naar huis!");
            showTitleAndActionBarToAlive(
                    ChatColor.AQUA + "Geen stemmen",
                    ChatColor.WHITE + "Terug naar huis",
                    ChatColor.AQUA + "Niemand heeft stemmen gekregen"
            );
            switchToReturnHomePhase();
            return;
        }

        UUID chosenId = topCandidates.get(0);
        Player accusedPlayer = Bukkit.getPlayer(chosenId);
        accusedPlayerId = chosenId;
        accusedDisplayName = (accusedPlayer != null) ? accusedPlayer.getName() : "Speler";

        sendAliveMessage(ChatColor.AQUA + "Meeste stemmen: " + ChatColor.WHITE + accusedDisplayName + ChatColor.AQUA + " (" + highestVotes + " stemmen)");
        sendAliveMessage(ChatColor.AQUA + "ga naar de rechtbank toe");
        showTitleAndActionBarToAlive(
                ChatColor.AQUA + accusedDisplayName,
                ChatColor.WHITE + "" + highestVotes + " stemmen",
                ChatColor.AQUA + "Meeste stemmen: " + accusedDisplayName + " - ga naar de rechtbank toe"
        );

        startCourtSpeech();
    }

    private void startCourtSpeech() {
        currentStage = Stage.RECHTBANK_SPEECH;
        secondsLeft = RECHTBANK_SPEECH_SECONDEN;
        refreshAllHuds();
        sendAliveMessage(ChatColor.AQUA + "Rechtbank gestart: " + accusedDisplayName + " heeft 2 minuten voor een speech.");
        showTitleAndActionBarToAlive(
                ChatColor.AQUA + "Rechtbank (2m)",
                ChatColor.WHITE + "Speech: " + accusedDisplayName,
                ChatColor.AQUA + accusedDisplayName + " houdt nu een speech (2 minuten)"
        );
        startTimer();
    }

    private void startVerdictVoting() {
        if (!gameActive || accusedPlayerId == null) {
            switchToReturnHomePhase();
            return;
        }

        currentStage = Stage.VERDICT_STEMMING;
        secondsLeft = 30;
        verdictVotes.clear();
        refreshAllHuds();

        sendAliveMessage(ChatColor.AQUA + "Speech is voorbij! Stem Schuldig of Onschuldig in het menu.");
        showTitleAndActionBarToAlive(
                ChatColor.AQUA + "Verdict stemming",
                ChatColor.WHITE + accusedDisplayName,
                ChatColor.AQUA + "Stem in het menu op Schuldig of Onschuldig"
        );

        for (UUID id : alivePlayers) {
            if (id.equals(accusedPlayerId)) continue;
            Player p = Bukkit.getPlayer(id);
            if (p != null && !isPlayerEliminatedOrDead(p) && !sabotagedPlayers.contains(id)) {
                openVerdictGUI(p);
            }
        }
        startTimer();
    }

    private void finishVerdictVoting() {
        if (!gameActive || accusedPlayerId == null) {
            switchToReturnHomePhase();
            return;
        }

        int guiltyCount = 0;
        int innocentCount = 0;
        for (Boolean isGuilty : verdictVotes.values()) {
            if (Boolean.TRUE.equals(isGuilty)) guiltyCount++;
            else innocentCount++;
        }

        sendAliveMessage(ChatColor.AQUA + "Uitslag voor " + accusedDisplayName + ": Schuldig (" + guiltyCount + ") vs Onschuldig (" + innocentCount + ").");
        sendActionBarToAlive(ChatColor.AQUA + "Uitslag " + accusedDisplayName + ": Schuldig " + guiltyCount + " - Onschuldig " + innocentCount);

        if (guiltyCount > innocentCount) {
            sendAliveMessage(ChatColor.AQUA + accusedDisplayName + " is SCHULDIG bevonden.");
            eliminatePlayer(accusedPlayerId, "Schuldig bevonden in rechtbank", true);
        } else {
            sendAliveMessage(ChatColor.AQUA + accusedDisplayName + " is vrijgesproken.");
        }

        if (gameActive) {
            dayCounter++;
            switchToReturnHomePhase();
        }
    }

    private void startTimer() {
        stopCycleTask();
        cycleTask = Bukkit.getScheduler().runTaskTimer(this, () -> {
            if (!gameActive || timerPaused) return;

            if (currentStage == Stage.NACHT && secondsLeft > 0 && secondsLeft % 45 == 0) {
                for (UUID id : alivePlayers) {
                    Player p = Bukkit.getPlayer(id);
                    if (p != null && !isPlayerEliminatedOrDead(p)) {
                        p.playSound(p.getLocation(), Sound.AMBIENT_CAVE, 0.55f, 0.85f);
                    }
                }
            }

            if (secondsLeft == 30 || secondsLeft == 10 || secondsLeft == 5) {
                sendAliveMessage(ChatColor.AQUA + "Nog " + secondsLeft + "s (" + currentStage.getLabel() + ").");
                sendActionBarToAlive(ChatColor.AQUA + "Nog " + secondsLeft + "s - " + currentStage.getLabel());
            }

            secondsLeft--;
            if (secondsLeft <= 0) {
                stopCycleTask();
                switch (currentStage) {
                    case NACHT -> switchToDayChatting();
                    case DAG_KLETSEN -> switchToDayMeeting();
                    case DAG_VERGADEREN -> switchToDayVoting();
                    case DAG_STEMMEN -> startBallotWait();
                    case STEMBUS_WACHT -> finishBallotWaitAndEnterCourt();
                    case RECHTBANK_SPEECH -> startVerdictVoting();
                    case VERDICT_STEMMING -> finishVerdictVoting();
                    case TERUG_NAAR_HUIS -> switchToNight();
                    default -> { }
                }
            }
        }, 20L, 20L);
    }

    private void giveVoteBook(Player p, String choiceText) {
        ItemStack book = new ItemStack(Material.WRITTEN_BOOK);
        BookMeta meta = (BookMeta) book.getItemMeta();
        if (meta != null) {
            meta.setTitle("Stembriefje");
            meta.setAuthor("STAFF VS WOLVEN");
            meta.addPage(ChatColor.DARK_AQUA + "STAFF VS WOLVEN\n\n" + ChatColor.BLACK + "Jouw stem:\n" + choiceText);
            book.setItemMeta(meta);
        }
        p.getInventory().addItem(book);
    }

    private void revivePlayer(Player target) {
        UUID id = target.getUniqueId();
        eliminatedPlayers.remove(id);
        nightKilledPlayers.remove(id);
        alivePlayers.add(id);
        target.setGameMode(GameMode.SURVIVAL);
        target.setHealth(20.0);
        target.setFoodLevel(20);
        if (currentStage == Stage.NACHT) {
            playSuspenseNightSound(target);
        }
        refreshPlayerHud(target);
        target.sendMessage(ChatColor.AQUA + "Je bent weer tot leven gewekt!");
        sendAliveMessage(ChatColor.AQUA + target.getName() + " is weer tot leven gewekt!");
    }

    private void checkKillerWin(UUID votedOutId, String votedOutName) {
        if (!gameActive) return;
        for (Map.Entry<UUID, UUID> entry : killerTargets.entrySet()) {
            if (entry.getValue().equals(votedOutId)) {
                UUID killerId = entry.getKey();
                if (alivePlayers.contains(killerId)) {
                    endGame(ChatColor.GOLD + "De Killer (" + getNameSafe(killerId) + ") wint direct omdat zijn doelwit " + votedOutName + " is weggestemd!");
                    return;
                }
            }
        }
    }

    private void eliminatePlayer(UUID targetId, String reason, boolean votedOut) {
        if (protectedPlayers.remove(targetId)) {
            if (!alivePlayers.contains(targetId) && nightKilledPlayers.remove(targetId)) {
                eliminatedPlayers.remove(targetId);
                alivePlayers.add(targetId);
            }
            Player protectedPlayer = Bukkit.getPlayer(targetId);
            if (protectedPlayer != null) {
                protectedPlayer.setGameMode(GameMode.SURVIVAL);
                protectedPlayer.sendMessage(ChatColor.AQUA + "De bescherming van de Builder heeft je gered!");
            }
            sendAliveMessage(ChatColor.AQUA + getNameSafe(targetId) + " werd aangevallen, maar is gered door de Builder!");
            return;
        }

        boolean wasAlive = alivePlayers.remove(targetId);
        boolean wasNightKilled = nightKilledPlayers.remove(targetId);
        if (!wasAlive && !wasNightKilled) return;
        eliminatedPlayers.add(targetId);

        Player target = Bukkit.getPlayer(targetId);
        String name = target != null ? target.getName() : getNameSafe(targetId);
        if (target != null) {
            target.setGameMode(GameMode.SPECTATOR);
            target.stopSound(Sound.MUSIC_DISC_5);
            target.stopSound(Sound.AMBIENT_CAVE);
            target.sendMessage(ChatColor.RED + "Je bent uitgeschakeld (" + reason + ").");
        }
        sendAliveMessage(ChatColor.AQUA + name + " is uitgeschakeld (" + reason + ").");

        Role role = playerRoles.get(targetId);
        if (votedOut && role == Role.NAR) {
            endGame(ChatColor.AQUA + "De Nar (" + name + ") is weggestemd en wint het spel!");
            return;
        }

        if (votedOut) {
            checkKillerWin(targetId, name);
            if (!gameActive) return;
        }

        if (role == Role.CREEPER) {
            List<UUID> candidates = new ArrayList<>(alivePlayers);
            candidates.remove(targetId);
            if (!candidates.isEmpty()) {
                UUID victimId = candidates.get(random.nextInt(candidates.size()));
                sendAliveMessage(ChatColor.GOLD + "[CREEPER] " + name + " was een Creeper en neemt " + getNameSafe(victimId) + " mee!");
                eliminatePlayer(victimId, "Meegenomen door Creeper (" + name + ")", false);
                if (!gameActive) return;
            }
        }

        checkWinConditions();
    }

    private void checkWinConditions() {
        if (!gameActive) return;
        int wolves = 0;
        int others = 0;

        for (UUID id : alivePlayers) {
            Role r = playerRoles.get(id);
            if (r != null && r.getTeam() == TeamType.SLECHT) wolves++;
            else others++;
        }

        if (wolves == 0) {
            endGame(ChatColor.AQUA + "Alle weerwolven zijn uitgeschakeld! Team Goed wint!");
        } else if (wolves >= others) {
            endGame(ChatColor.AQUA + "De Weerwolven zijn in de meerderheid! Team Slecht wint!");
        }
    }

    private void endGame(String message) {
        gameActive = false;
        timerPaused = false;
        globalChatMuted = false;
        currentStage = Stage.GEEN;
        stopCycleTask();
        cancelScheduledTasks();

        clearNightMusic();
        setNameTagsHidden(false);
        removeAllLuckPermsColors();
        clearAllGameItemsAndScoreboards();

        Bukkit.broadcastMessage(ChatColor.AQUA + "========================================");
        Bukkit.broadcastMessage(message);
        Bukkit.broadcastMessage(ChatColor.AQUA + "========================================");
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.setGameMode(GameMode.SURVIVAL);
        }
    }

    private ItemStack createStyledItem(Material material, int customModelData, String title, String... lines) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(title);
            if (customModelData > 0) meta.setCustomModelData(customModelData);
            List<String> lore = new ArrayList<>(Arrays.asList(lines));
            meta.setLore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack createPlayerHeadItem(UUID uuid, String name, PlayerColor color) {
        ItemStack skull = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta meta = (SkullMeta) skull.getItemMeta();
        if (meta != null) {
            Player onlineTarget = Bukkit.getPlayer(uuid);
            if (onlineTarget != null) {
                meta.setOwningPlayer(onlineTarget);
            } else {
                meta.setOwningPlayer(Bukkit.getOfflinePlayer(uuid));
            }

            ChatColor c = color != null ? color.getChatColor() : ChatColor.AQUA;
            String colorLabel = color != null ? color.getDisplayName() : "Geen kleur";

            meta.setDisplayName(c + "" + ChatColor.BOLD + name);
            meta.setLore(List.of(
                    ChatColor.GRAY + "Kleur: " + c + colorLabel
            ));
            skull.setItemMeta(meta);
        }
        return skull;
    }

    private ItemStack createAdminPlayerRoleHeadItem(UUID uuid) {
        String name = getNameSafe(uuid);
        PlayerColor color = playerColors.get(uuid);
        Role role = playerRoles.get(uuid);

        ChatColor c = color != null ? color.getChatColor() : ChatColor.AQUA;
        String colorLabel = color != null ? color.getDisplayName() : "Geen";
        String roleLabel = role != null ? role.getTeam().getColor() + role.getName() : ChatColor.GRAY + "Geen rol";
        String statusLabel = nightKilledPlayers.contains(uuid)
                ? ChatColor.RED + "Nacht-kill (Spectator)"
                : (alivePlayers.contains(uuid) ? ChatColor.GREEN + "Levend" : ChatColor.RED + "Uitgeschakeld");
        String extraStatus = (sabotagedPlayers.contains(uuid) ? " | Gesaboteerd" : "")
                + (protectedPlayers.contains(uuid) ? " | Beschermd" : "");

        ItemStack skull = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta meta = (SkullMeta) skull.getItemMeta();
        if (meta != null) {
            Player onlineTarget = Bukkit.getPlayer(uuid);
            if (onlineTarget != null) {
                meta.setOwningPlayer(onlineTarget);
            } else {
                meta.setOwningPlayer(Bukkit.getOfflinePlayer(uuid));
            }
            meta.setDisplayName(c + "" + ChatColor.BOLD + name);
            meta.setLore(List.of(
                    ChatColor.GRAY + "Rol: " + roleLabel,
                    ChatColor.GRAY + "Kleur: " + c + colorLabel,
                    ChatColor.GRAY + "Status: " + statusLabel + ChatColor.YELLOW + extraStatus,
                    ChatColor.AQUA + "Klik om speler te beheren"
            ));
            skull.setItemMeta(meta);
        }
        return skull;
    }

    private ItemStack createSelfInfoHeadItem(Player p) {
        ItemStack skull = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta meta = (SkullMeta) skull.getItemMeta();
        if (meta != null) {
            meta.setOwningPlayer(p);

            PlayerColor color = playerColors.get(p.getUniqueId());
            Role role = playerRoles.get(p.getUniqueId());

            ChatColor c = color != null ? color.getChatColor() : ChatColor.AQUA;
            String colorLabel = color != null ? color.getDisplayName() : "Geen kleur";
            String roleLabel = role != null ? role.getTeam().getColor() + role.getName() : ChatColor.GRAY + "Geen rol";
            String roleDesc = role != null ? ChatColor.GRAY + role.getDescription() : ChatColor.GRAY + "Start een potje om een rol te krijgen.";

            meta.setDisplayName(c + "" + ChatColor.BOLD + p.getName());
            meta.setLore(List.of(
                    ChatColor.GRAY + "Naam: " + ChatColor.WHITE + p.getName(),
                    ChatColor.GRAY + "Kleur: " + c + colorLabel,
                    ChatColor.GRAY + "Rol: " + roleLabel,
                    roleDesc
            ));
            skull.setItemMeta(meta);
        }
        return skull;
    }

    private void placeSelfHeadBottomRight(Inventory gui, Player p, int size) {
        int bottomRightSlot = size - 1;
        gui.setItem(bottomRightSlot, createSelfInfoHeadItem(p));
    }

    private void fillLightBlueBackground(Inventory gui, int size) {
        ItemStack lightBlue = createStyledItem(Material.LIGHT_BLUE_STAINED_GLASS_PANE, 0, ChatColor.AQUA + " ");
        ItemStack blueBorder = createStyledItem(Material.BLUE_STAINED_GLASS_PANE, 0, ChatColor.BLUE + " ");

        for (int i = 0; i < size; i++) gui.setItem(i, lightBlue);
        for (int col = 0; col < 9; col++) {
            gui.setItem(col, blueBorder);
            if (size >= 18) gui.setItem(size - 9 + col, blueBorder);
        }
    }

    private void openMainGUI(Player p) {
        Inventory gui = Bukkit.createInventory(null, 27, ChatColor.DARK_AQUA + "STAFF VS WOLVEN - Menu");
        fillLightBlueBackground(gui, 27);

        gui.setItem(10, createStyledItem(Material.CLOCK, 1001,
                ChatColor.AQUA + "" + ChatColor.BOLD + "Spelverloop",
                ChatColor.GRAY + "Nacht (2m), Dag (1,5m kletsen + 1,5m vergaderen),",
                ChatColor.GRAY + "Stemmen (30s), Stembus (15s) & Rechtbank (2m)."));

        gui.setItem(12, createStyledItem(Material.WRITTEN_BOOK, 1002,
                ChatColor.AQUA + "" + ChatColor.BOLD + "Stemmen",
                ChatColor.GRAY + "Stem bij het kampvuur met /ww stem <naam>",
                ChatColor.GRAY + "of sla over met /ww skip."));

        gui.setItem(14, createStyledItem(Material.PLAYER_HEAD, 1012,
                ChatColor.AQUA + "" + ChatColor.BOLD + "Deelnemers",
                ChatColor.GRAY + "Bekijk wie meedoet en hun kleur."));

        gui.setItem(16, createStyledItem(Material.EMERALD, 1003,
                ChatColor.AQUA + "" + ChatColor.BOLD + "Rollen",
                ChatColor.GRAY + "Emerald = Goed | Redstone = Slecht | Copper = Neutraal"));

        gui.setItem(22, createStyledItem(Material.BARRIER, 1004, ChatColor.RED + "Sluiten"));
        placeSelfHeadBottomRight(gui, p, 27);

        p.openInventory(gui);
    }

    private void openGameFlowGUI(Player p) {
        Inventory gui = Bukkit.createInventory(null, 27, ChatColor.DARK_AQUA + "STAFF VS WOLVEN - Spelverloop");
        fillLightBlueBackground(gui, 27);

        gui.setItem(10, createStyledItem(Material.BLUE_CANDLE, 1008,
                ChatColor.AQUA + "" + ChatColor.BOLD + "1. Nacht (2m) & Terug naar Huis (30s)",
                ChatColor.GRAY + "Gebruik /ww kill + /ww vermoord <naam>",
                ChatColor.GRAY + "(pas op voor Bewaker-vallen en Creeper-explosies!)."));

        gui.setItem(13, createStyledItem(Material.SUNFLOWER, 1009,
                ChatColor.AQUA + "" + ChatColor.BOLD + "2. Dag: Kletsen (1,5m) & Vergaderen (1,5m)",
                ChatColor.GRAY + "Eerst 1,5m in groepjes van 2-3 op een bankje,",
                ChatColor.GRAY + "daarna naar het kampvuur voor 1,5m vergaderen."));

        gui.setItem(16, createStyledItem(Material.ANVIL, 1010,
                ChatColor.AQUA + "" + ChatColor.BOLD + "3. Stemmen (30s), Stembus (15s) & Rechtbank",
                ChatColor.GRAY + "30s stemmen bij het kampvuur, 15s stembussen,",
                ChatColor.GRAY + "daarna rechtbank (2m speech) en verdict."));

        gui.setItem(22, createStyledItem(Material.ARROW, 1005, ChatColor.AQUA + "Terug naar Menu"));
        placeSelfHeadBottomRight(gui, p, 27);

        p.openInventory(gui);
    }

    private void openVotingGuideGUI(Player p) {
        Inventory gui = Bukkit.createInventory(null, 27, ChatColor.DARK_AQUA + "STAFF VS WOLVEN - Stemmen");
        fillLightBlueBackground(gui, 27);

        gui.setItem(11, createStyledItem(Material.WRITTEN_BOOK, 1006,
                ChatColor.AQUA + "" + ChatColor.BOLD + "Stemmen bij het kampvuur (30s)",
                ChatColor.GRAY + "Ga naar het kampvuur en gebruik /ww stem <naam>",
                ChatColor.GRAY + "en doe daarna je stem in de stembus (15s)."));

        gui.setItem(15, createStyledItem(Material.LIGHT_BLUE_DYE, 1007,
                ChatColor.AQUA + "" + ChatColor.BOLD + "Overslaan met /ww skip",
                ChatColor.GRAY + "Gebruik /ww skip als je niemand wilt nomineren.",
                ChatColor.GRAY + "Na de stembussen volgt de rechtbank (2m)."));

        gui.setItem(22, createStyledItem(Material.ARROW, 1005, ChatColor.AQUA + "Terug naar Menu"));
        placeSelfHeadBottomRight(gui, p, 27);

        p.openInventory(gui);
    }

    private void openRolesGUI(Player p) {
        Inventory gui = Bukkit.createInventory(null, 36, ChatColor.DARK_AQUA + "STAFF VS WOLVEN - Rollen");
        fillLightBlueBackground(gui, 36);

        int[] roleSlots = {
                10, 11, 12, 13, 14, 15, 16,
                19, 20, 21, 22, 23, 24, 25
        };

        Role[] roles = Role.values();
        for (int i = 0; i < roles.length && i < roleSlots.length; i++) {
            Role role = roles[i];
            TeamType team = role.getTeam();

            gui.setItem(roleSlots[i], createStyledItem(
                    team.getGuiMaterial(),
                    2000 + i,
                    team.getColor() + "" + ChatColor.BOLD + role.getName(),
                    ChatColor.GRAY + "Team: " + team.getColor() + team.getLabel(),
                    ChatColor.WHITE + role.getDescription()
            ));
        }

        gui.setItem(31, createStyledItem(Material.ARROW, 1005, ChatColor.AQUA + "Terug naar Menu"));
        placeSelfHeadBottomRight(gui, p, 36);

        p.openInventory(gui);
    }

    private void openPlayersGUI(Player p) {
        Inventory gui = Bukkit.createInventory(null, 36, ChatColor.DARK_AQUA + "STAFF VS WOLVEN - Deelnemers");
        fillLightBlueBackground(gui, 36);

        int[] slots = {
                10, 11, 12, 13, 14, 15, 16,
                19, 20, 21, 22, 23, 24, 25
        };

        int index = 0;
        for (UUID uuid : playerColors.keySet()) {
            if (index >= slots.length) break;
            String playerName = getNameSafe(uuid);
            PlayerColor color = playerColors.get(uuid);
            gui.setItem(slots[index++], createPlayerHeadItem(uuid, playerName, color));
        }

        gui.setItem(31, createStyledItem(Material.ARROW, 1005, ChatColor.AQUA + "Terug naar Menu"));
        placeSelfHeadBottomRight(gui, p, 36);
        p.openInventory(gui);
    }

    private void openWolfKillTargetGUI(Player wolf) {
        Inventory gui = Bukkit.createInventory(null, 36, ChatColor.DARK_AQUA + "STAFF VS WOLVEN - Huizen");
        fillLightBlueBackground(gui, 36);

        int[] slots = {
                10, 11, 12, 13, 14, 15, 16,
                19, 20, 21, 22, 23, 24, 25
        };

        int index = 0;
        for (UUID uuid : playerColors.keySet()) {
            if (uuid.equals(wolf.getUniqueId())) continue;
            if (!alivePlayers.contains(uuid)) continue;
            if (index >= slots.length) break;

            String targetName = getNameSafe(uuid);
            PlayerColor color = playerColors.get(uuid);
            ChatColor c = color != null ? color.getChatColor() : ChatColor.AQUA;
            String colorLabel = color != null ? color.getDisplayName() : "Geen kleur";

            ItemStack skull = new ItemStack(Material.PLAYER_HEAD);
            SkullMeta meta = (SkullMeta) skull.getItemMeta();
            if (meta != null) {
                Player onlineTarget = Bukkit.getPlayer(uuid);
                if (onlineTarget != null) {
                    meta.setOwningPlayer(onlineTarget);
                } else {
                    meta.setOwningPlayer(Bukkit.getOfflinePlayer(uuid));
                }
                meta.setDisplayName(c + "" + ChatColor.BOLD + targetName);
                meta.setLore(List.of(
                        ChatColor.GRAY + "Kleur: " + c + colorLabel,
                        ChatColor.AQUA + "Klik om naar het huis te teleporteren",
                        ChatColor.GRAY + "Gebruik daarna /ww vermoord " + targetName
                ));
                skull.setItemMeta(meta);
            }
            gui.setItem(slots[index++], skull);
        }

        gui.setItem(31, createStyledItem(Material.BARRIER, 1004, ChatColor.RED + "Sluiten"));
        placeSelfHeadBottomRight(gui, wolf, 36);
        wolf.openInventory(gui);
    }

    private void openMurderConfirmGUI(Player wolf, Player target) {
        Inventory gui = Bukkit.createInventory(null, 27, ChatColor.DARK_AQUA + "Vermoord: " + target.getName());
        fillLightBlueBackground(gui, 27);

        PlayerColor color = playerColors.get(target.getUniqueId());
        ChatColor c = color != null ? color.getChatColor() : ChatColor.AQUA;

        gui.setItem(4, createStyledItem(Material.IRON_SWORD, 1040,
                ChatColor.AQUA + "" + ChatColor.BOLD + "Bevestig moord",
                ChatColor.WHITE + "Weet je zeker dat je " + c + target.getName() + ChatColor.WHITE + " wilt vermoorden?"));

        gui.setItem(11, createStyledItem(Material.EMERALD_BLOCK, 1041,
                ChatColor.GREEN + "" + ChatColor.BOLD + "JA",
                ChatColor.GRAY + "Vermoord " + target.getName() + " in deze nacht"));

        gui.setItem(15, createStyledItem(Material.REDSTONE_BLOCK, 1042,
                ChatColor.RED + "" + ChatColor.BOLD + "NEE",
                ChatColor.GRAY + "Annuleren en terug"));

        placeSelfHeadBottomRight(gui, wolf, 27);
        wolf.openInventory(gui);
    }

    private void openAdminControlPanel(Player p) {
        Inventory gui = Bukkit.createInventory(null, 36, ChatColor.DARK_AQUA + "Admin Control Panel");
        fillLightBlueBackground(gui, 36);

        gui.setItem(4, createStyledItem(Material.BEACON, 2000,
                ChatColor.AQUA + "" + ChatColor.BOLD + "STAFF VS WOLVEN - Admin",
                ChatColor.GRAY + "Dag: " + dayCounter + " | Fase: " + currentStage.getLabel(),
                ChatColor.GRAY + "Timer: " + secondsLeft + "s | Chat mute: " + (globalChatMuted ? "AAN" : "UIT")));

        gui.setItem(10, createStyledItem(Material.NAME_TAG, 2020,
                ChatColor.AQUA + "" + ChatColor.BOLD + "Spelers & Rollen",
                ChatColor.GRAY + "Bekijk alle rollen en beheer spelers."));

        gui.setItem(12, createStyledItem(Material.GOLDEN_APPLE, 2021,
                ChatColor.GREEN + "" + ChatColor.BOLD + "Healen & Herstellen",
                ChatColor.GRAY + "Heal alle spelers of herstel één speler."));

        gui.setItem(13, createStyledItem(Material.CLOCK, 2022,
                ChatColor.AQUA + "" + ChatColor.BOLD + "Fases & Tijd",
                ChatColor.GRAY + "Start fases en pas timer/dag aan."));

        gui.setItem(14, createStyledItem(Material.COMPASS, 2023,
                ChatColor.AQUA + "" + ChatColor.BOLD + "Wereld & Chat",
                ChatColor.GRAY + "Teleporteer spelers, mute chat & namen."));

        gui.setItem(16, createStyledItem(Material.TNT, 2024,
                ChatColor.GOLD + "" + ChatColor.BOLD + "Noodacties & Win",
                ChatColor.GRAY + "Forceer winst, print rollen of start nieuw potje."));

        gui.setItem(20, createStyledItem(Material.REPEATER, 2007,
                ChatColor.AQUA + (timerPaused ? "Hervat Timer" : "Pauzeer Timer")));
        gui.setItem(22, createStyledItem(Material.REDSTONE_BLOCK, 2008,
                ChatColor.RED + "Stop Potje"));
        gui.setItem(24, createStyledItem(Material.BARRIER, 1004,
                ChatColor.RED + "Sluiten"));

        placeSelfHeadBottomRight(gui, p, 36);
        p.openInventory(gui);
    }

    private void openAdminRolesOverviewGUI(Player p) {
        Inventory gui = Bukkit.createInventory(null, 45, ChatColor.DARK_AQUA + "Admin - Spelers & Rollen");
        fillLightBlueBackground(gui, 45);

        int[] slots = {
                10, 11, 12, 13, 14, 15, 16,
                19, 20, 21, 22, 23, 24, 25,
                28, 29, 30, 31, 32, 33, 34
        };

        List<UUID> allParticipants = new ArrayList<>(playerColors.keySet());
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (!allParticipants.contains(online.getUniqueId())) {
                allParticipants.add(online.getUniqueId());
            }
        }

        int idx = 0;
        for (UUID uuid : allParticipants) {
            if (idx >= slots.length) break;
            gui.setItem(slots[idx++], createAdminPlayerRoleHeadItem(uuid));
        }

        gui.setItem(39, createStyledItem(Material.ARROW, 1005, ChatColor.AQUA + "Terug naar Admin"));
        gui.setItem(41, createStyledItem(Material.BARRIER, 1004, ChatColor.RED + "Sluiten"));
        placeSelfHeadBottomRight(gui, p, 45);
        p.openInventory(gui);
    }

    private void openAdminHealMenuGUI(Player p) {
        Inventory gui = Bukkit.createInventory(null, 45, ChatColor.DARK_AQUA + "Admin - Healen & Herstellen");
        fillLightBlueBackground(gui, 45);

        gui.setItem(4, createStyledItem(Material.GOLDEN_APPLE, 2025,
                ChatColor.GREEN + "" + ChatColor.BOLD + "Heal Alle Spelers",
                ChatColor.GRAY + "Zet iedereen in SURVIVAL, 20 HP, vol eten",
                ChatColor.GRAY + "en herstel uitgeschakelde/nacht-kill spelers."));

        int[] slots = {
                10, 11, 12, 13, 14, 15, 16,
                19, 20, 21, 22, 23, 24, 25,
                28, 29, 30, 31, 32, 33, 34
        };

        List<UUID> allParticipants = new ArrayList<>(playerColors.keySet());
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (!allParticipants.contains(online.getUniqueId())) {
                allParticipants.add(online.getUniqueId());
            }
        }

        int idx = 0;
        for (UUID uuid : allParticipants) {
            if (idx >= slots.length) break;
            ItemStack skull = createAdminPlayerRoleHeadItem(uuid);
            ItemMeta meta = skull.getItemMeta();
            if (meta != null) {
                meta.setLore(List.of(
                        ChatColor.GREEN + "Klik om " + getNameSafe(uuid) + " direct te healen & reviven"
                ));
                skull.setItemMeta(meta);
            }
            gui.setItem(slots[idx++], skull);
        }

        gui.setItem(39, createStyledItem(Material.ARROW, 1005, ChatColor.AQUA + "Terug naar Admin"));
        gui.setItem(41, createStyledItem(Material.BARRIER, 1004, ChatColor.RED + "Sluiten"));
        placeSelfHeadBottomRight(gui, p, 45);
        p.openInventory(gui);
    }

    private void openAdminPlayerActionsGUI(Player admin, UUID targetId) {
        adminSelectedTarget.put(admin.getUniqueId(), targetId);
        String targetName = getNameSafe(targetId);
        Role role = playerRoles.get(targetId);
        PlayerColor color = playerColors.get(targetId);

        Inventory gui = Bukkit.createInventory(null, 36, ChatColor.DARK_AQUA + "Admin Speler: " + targetName);
        fillLightBlueBackground(gui, 36);

        gui.setItem(4, createStyledItem(Material.PLAYER_HEAD, 2030,
                ChatColor.AQUA + "" + ChatColor.BOLD + targetName,
                ChatColor.GRAY + "Rol: " + (role != null ? role.getTeam().getColor() + role.getName() : "Geen"),
                ChatColor.GRAY + "Kleur: " + (color != null ? color.getChatColor() + color.getDisplayName() : "Geen")));

        gui.setItem(10, createStyledItem(Material.GOLDEN_APPLE, 2031,
                ChatColor.GREEN + "" + ChatColor.BOLD + "Heal & Revive",
                ChatColor.GRAY + "Maakt levend/survival, 20 HP, vol eten en haalt nacht-kill weg."));

        gui.setItem(11, createStyledItem(Material.WITHER_SKELETON_SKULL, 2032,
                ChatColor.RED + "" + ChatColor.BOLD + "Schakel Uit",
                ChatColor.GRAY + "Elimineert deze speler direct en zet in spectator."));

        gui.setItem(12, createStyledItem(Material.SHIELD, 2033,
                ChatColor.AQUA + "" + ChatColor.BOLD + "Geef Bescherming",
                ChatColor.GRAY + "Beschermt deze speler tegen 1 volgende aanval."));

        gui.setItem(13, createStyledItem(Material.FEATHER, 2034,
                ChatColor.YELLOW + "" + ChatColor.BOLD + "Toggle Sabotage",
                ChatColor.GRAY + "Zet sabotage aan of uit voor deze speler."));

        gui.setItem(14, createStyledItem(Material.COMMAND_BLOCK, 2035,
                ChatColor.LIGHT_PURPLE + "" + ChatColor.BOLD + "Reroll Willekeurige Rol",
                ChatColor.GRAY + "Geeft deze speler een nieuwe willekeurige rol."));

        gui.setItem(15, createStyledItem(Material.ENDER_PEARL, 2036,
                ChatColor.AQUA + "" + ChatColor.BOLD + "Teleporteer Naar Huis",
                ChatColor.GRAY + "Teleporteert deze speler naar zijn/haar eigen kleurhuis."));

        gui.setItem(16, createStyledItem(Material.COMPASS, 2037,
                ChatColor.GREEN + "" + ChatColor.BOLD + "TP Speler Naar Mij",
                ChatColor.GRAY + "Haalt deze speler naar jouw huidige locatie."));

        gui.setItem(31, createStyledItem(Material.ARROW, 2020, ChatColor.AQUA + "Terug naar Spelers & Rollen"));
        placeSelfHeadBottomRight(gui, admin, 36);
        admin.openInventory(gui);
    }

    private void openAdminTimeFlowGUI(Player p) {
        Inventory gui = Bukkit.createInventory(null, 45, ChatColor.DARK_AQUA + "Admin - Fases & Tijd");
        fillLightBlueBackground(gui, 45);

        gui.setItem(4, createStyledItem(Material.CLOCK, 2040,
                ChatColor.AQUA + "Dag " + dayCounter + " | " + currentStage.getLabel(),
                ChatColor.GRAY + "Resterend: " + secondsLeft + " seconden"));

        gui.setItem(10, createStyledItem(Material.BLUE_CANDLE, 2001, ChatColor.AQUA + "Start Nacht (2m)"));
        gui.setItem(11, createStyledItem(Material.OAK_DOOR, 2003, ChatColor.AQUA + "Start Terug naar Huis (30s)"));
        gui.setItem(12, createStyledItem(Material.SUNFLOWER, 2002, ChatColor.AQUA + "Start Dag Kletsen (1,5m)"));
        gui.setItem(13, createStyledItem(Material.BOOKSHELF, 2014, ChatColor.AQUA + "Start Dag Vergaderen (1,5m)"));
        gui.setItem(14, createStyledItem(Material.PAPER, 2013, ChatColor.AQUA + "Start Stemmen (30s)"));
        gui.setItem(15, createStyledItem(Material.BELL, 2004, ChatColor.AQUA + "Start Stembus (15s)"));
        gui.setItem(16, createStyledItem(Material.ANVIL, 2005, ChatColor.AQUA + "Start Rechtbank Speech (2m)"));

        gui.setItem(19, createStyledItem(Material.EMERALD_BLOCK, 2006, ChatColor.AQUA + "Start Verdict Stemming"));
        gui.setItem(20, createStyledItem(Material.LIME_DYE, 2041, ChatColor.GREEN + "+30 Seconden"));
        gui.setItem(21, createStyledItem(Material.PINK_DYE, 2042, ChatColor.RED + "-30 Seconden"));
        gui.setItem(22, createStyledItem(Material.EMERALD, 2043, ChatColor.GREEN + "Dag +1"));
        gui.setItem(23, createStyledItem(Material.COAL, 2044, ChatColor.YELLOW + "Dag -1"));
        gui.setItem(24, createStyledItem(Material.REPEATER, 2007, ChatColor.AQUA + (timerPaused ? "Hervat Timer" : "Pauzeer Timer")));
        gui.setItem(25, createStyledItem(Material.COMPASS, 2046, ChatColor.AQUA + "Volgende Fase Nu"));

        gui.setItem(39, createStyledItem(Material.ARROW, 1005, ChatColor.AQUA + "Terug naar Admin"));
        gui.setItem(41, createStyledItem(Material.BARRIER, 1004, ChatColor.RED + "Sluiten"));
        placeSelfHeadBottomRight(gui, p, 45);
        p.openInventory(gui);
    }

    private void openAdminWorldChatGUI(Player p) {
        Inventory gui = Bukkit.createInventory(null, 36, ChatColor.DARK_AQUA + "Admin - Wereld & Chat");
        fillLightBlueBackground(gui, 36);

        gui.setItem(10, createStyledItem(Material.CAMPFIRE, 2050,
                ChatColor.GOLD + "Alle Levende Spelers -> Kampvuur",
                ChatColor.GRAY + "Teleporteert levende spelers naar jouw huidige plek."));

        gui.setItem(11, createStyledItem(Material.OAK_DOOR, 2051,
                ChatColor.AQUA + "Alle Levende Spelers -> Huis",
                ChatColor.GRAY + "Stuurt elke levende speler naar zijn/haar kleurhuis."));

        gui.setItem(12, createStyledItem(Material.PAPER, 2052,
                ChatColor.YELLOW + (globalChatMuted ? "Unmute Globale Chat" : "Mute Globale Chat"),
                ChatColor.GRAY + "Schakelt chat voor niet-admins aan of uit."));

        gui.setItem(14, createStyledItem(Material.BLACK_WOOL, 2053,
                ChatColor.DARK_GRAY + "Verberg Namen Boven Hoofden",
                ChatColor.GRAY + "Verbergt nametags voor spelers."));

        gui.setItem(15, createStyledItem(Material.WHITE_WOOL, 2054,
                ChatColor.WHITE + "Toon Namen Boven Hoofden",
                ChatColor.GRAY + "Zet nametags weer zichtbaar."));

        gui.setItem(31, createStyledItem(Material.ARROW, 1005, ChatColor.AQUA + "Terug naar Admin"));
        placeSelfHeadBottomRight(gui, p, 36);
        p.openInventory(gui);
    }

    private void openAdminEmergencyGUI(Player p) {
        Inventory gui = Bukkit.createInventory(null, 36, ChatColor.DARK_AQUA + "Admin - Noodacties & Win");
        fillLightBlueBackground(gui, 36);

        gui.setItem(10, createStyledItem(Material.EMERALD_BLOCK, 2060,
                ChatColor.GREEN + "" + ChatColor.BOLD + "Forceer Win: Team Goed",
                ChatColor.GRAY + "Beëindigt het potje met winst voor Team Goed."));

        gui.setItem(11, createStyledItem(Material.REDSTONE_BLOCK, 2061,
                ChatColor.RED + "" + ChatColor.BOLD + "Forceer Win: Team Slecht",
                ChatColor.GRAY + "Beëindigt het potje met winst voor Team Slecht."));

        gui.setItem(13, createStyledItem(Material.SPYGLASS, 2063,
                ChatColor.AQUA + "" + ChatColor.BOLD + "Print Alle Rollen in Chat",
                ChatColor.GRAY + "Stuurt een overzicht van alle spelers en rollen naar jou."));

        gui.setItem(15, createStyledItem(Material.FIREWORK_ROCKET, 2064,
                ChatColor.LIGHT_PURPLE + "" + ChatColor.BOLD + "Nieuw Potje Starten",
                ChatColor.GRAY + "Deelt rollen & kleuren opnieuw uit en start Nacht 1."));

        gui.setItem(31, createStyledItem(Material.ARROW, 1005, ChatColor.AQUA + "Terug naar Admin"));
        placeSelfHeadBottomRight(gui, p, 36);
        p.openInventory(gui);
    }

    private void openVerdictGUI(Player p) {
        String targetLabel = (accusedDisplayName != null) ? accusedDisplayName : "Verdachte";
        Inventory gui = Bukkit.createInventory(null, 27, ChatColor.DARK_AQUA + "Verdict: " + targetLabel);
        fillLightBlueBackground(gui, 27);

        gui.setItem(11, createStyledItem(Material.REDSTONE_BLOCK, 1030, ChatColor.RED + "" + ChatColor.BOLD + "SCHULDIG"));
        gui.setItem(15, createStyledItem(Material.EMERALD_BLOCK, 1031, ChatColor.GREEN + "" + ChatColor.BOLD + "ONSCHULDIG"));

        p.openInventory(gui);
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        String title = ChatColor.stripColor(event.getView().getTitle());
        if (!title.startsWith("STAFF VS WOLVEN")
                && !title.startsWith("Admin Control Panel")
                && !title.startsWith("Admin -")
                && !title.startsWith("Admin Speler:")
                && !title.startsWith("Verdict:")
                && !title.startsWith("Vermoord:")) {
            return;
        }

        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player p)) return;

        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || !clicked.hasItemMeta() || !clicked.getItemMeta().hasDisplayName()) return;

        String plainName = ChatColor.stripColor(clicked.getItemMeta().getDisplayName());

        if (plainName.equals("Sluiten")) {
            p.closeInventory();
            return;
        }

        if (plainName.equals("Terug naar Menu")) {
            openMainGUI(p);
            return;
        }

        if (plainName.equals("Terug naar Admin")) {
            if (isAdmin(p)) openAdminControlPanel(p);
            return;
        }

        if (plainName.equals("Terug naar Spelers & Rollen")) {
            if (isAdmin(p)) openAdminRolesOverviewGUI(p);
            return;
        }

        if (title.startsWith("Vermoord:")) {
            UUID targetId = pendingMurderConfirm.remove(p.getUniqueId());
            if (plainName.equals("JA")) {
                if (!gameActive || currentStage != Stage.NACHT || !isWolfRole(playerRoles.get(p.getUniqueId()))) {
                    p.sendMessage(ChatColor.RED + "Je kunt dit alleen als Weerwolf in de nacht bevestigen.");
                    p.closeInventory();
                    return;
                }
                if (targetId == null) {
                    p.closeInventory();
                    return;
                }
                if (triggerBewakerTrapIfPresent(p, targetId)) {
                    p.closeInventory();
                    return;
                }
                Player targetPlayer = Bukkit.getPlayer(targetId);
                if (targetPlayer != null && alivePlayers.contains(targetId) && !nightKilledPlayers.contains(targetId)) {
                    performNightKill(p, targetPlayer);
                } else {
                    p.sendMessage(ChatColor.RED + "Deze speler is niet meer beschikbaar om te vermoorden.");
                }
                p.closeInventory();
                return;
            } else if (plainName.equals("NEE")) {
                p.sendMessage(ChatColor.GRAY + "Moord geannuleerd.");
                p.closeInventory();
                return;
            }
            return;
        }

        if (title.equals("STAFF VS WOLVEN - Huizen")) {
            if (!gameActive || currentStage != Stage.NACHT || !isWolfRole(playerRoles.get(p.getUniqueId()))) {
                p.sendMessage(ChatColor.RED + "Je kunt dit menu alleen als Weerwolf in de nacht gebruiken.");
                p.closeInventory();
                return;
            }
            for (UUID targetUuid : playerColors.keySet()) {
                if (getNameSafe(targetUuid).equalsIgnoreCase(plainName)) {
                    PlayerColor targetColor = playerColors.get(targetUuid);
                    if (targetColor != null) {
                        World targetWorld = getWeerwolvenWorld(p);
                        p.teleport(targetColor.toHouseLocation(targetWorld));
                        p.sendMessage(ChatColor.AQUA + "Geteleporteerd naar het huis van " + plainName
                                + " (" + targetColor.getDisplayName() + ") in wereld " + targetWorld.getName() + ".");
                        p.sendMessage(ChatColor.GRAY + "Gebruik /ww vermoord " + plainName + " om deze speler te vermoorden.");
                    }
                    p.closeInventory();
                    return;
                }
            }
            return;
        }

        if (title.equals("STAFF VS WOLVEN - Menu")) {
            switch (plainName) {
                case "Spelverloop" -> openGameFlowGUI(p);
                case "Stemmen" -> openVotingGuideGUI(p);
                case "Deelnemers" -> openPlayersGUI(p);
                case "Rollen" -> openRolesGUI(p);
            }
            return;
        }

        if (title.equals("Admin - Spelers & Rollen")) {
            if (!isAdmin(p)) return;
            for (UUID uuid : playerColors.keySet()) {
                if (getNameSafe(uuid).equalsIgnoreCase(plainName)) {
                    openAdminPlayerActionsGUI(p, uuid);
                    return;
                }
            }
            for (Player online : Bukkit.getOnlinePlayers()) {
                if (online.getName().equalsIgnoreCase(plainName)) {
                    openAdminPlayerActionsGUI(p, online.getUniqueId());
                    return;
                }
            }
            return;
        }

        if (title.equals("Admin - Healen & Herstellen")) {
            if (!isAdmin(p)) return;
            if (plainName.equals("Heal Alle Spelers")) {
                adminHealAllPlayers(p);
                openAdminHealMenuGUI(p);
                return;
            }
            for (UUID uuid : playerColors.keySet()) {
                if (getNameSafe(uuid).equalsIgnoreCase(plainName)) {
                    adminHealAndRestorePlayer(p, uuid);
                    openAdminHealMenuGUI(p);
                    return;
                }
            }
            for (Player online : Bukkit.getOnlinePlayers()) {
                if (online.getName().equalsIgnoreCase(plainName)) {
                    adminHealAndRestorePlayer(p, online.getUniqueId());
                    openAdminHealMenuGUI(p);
                    return;
                }
            }
            return;
        }

        if (title.startsWith("Admin Speler:")) {
            if (!isAdmin(p)) return;
            UUID targetId = adminSelectedTarget.get(p.getUniqueId());
            if (targetId == null) return;
            Player targetOnline = Bukkit.getPlayer(targetId);

            switch (plainName) {
                case "Heal & Revive" -> {
                    adminHealAndRestorePlayer(p, targetId);
                    openAdminPlayerActionsGUI(p, targetId);
                }
                case "Schakel Uit" -> {
                    eliminatePlayer(targetId, "Uitgeschakeld door Admin", false);
                    openAdminPlayerActionsGUI(p, targetId);
                }
                case "Geef Bescherming" -> {
                    protectedPlayers.add(targetId);
                    p.sendMessage(ChatColor.AQUA + "[ADMIN] " + getNameSafe(targetId) + " is nu beschermd tegen 1 aanval.");
                    if (targetOnline != null) targetOnline.sendMessage(ChatColor.AQUA + "Je hebt bescherming gekregen van een Admin.");
                    openAdminPlayerActionsGUI(p, targetId);
                }
                case "Toggle Sabotage" -> {
                    if (sabotagedPlayers.contains(targetId)) {
                        sabotagedPlayers.remove(targetId);
                        p.sendMessage(ChatColor.AQUA + "[ADMIN] Sabotage verwijderd bij " + getNameSafe(targetId) + ".");
                    } else {
                        sabotagedPlayers.add(targetId);
                        p.sendMessage(ChatColor.YELLOW + "[ADMIN] " + getNameSafe(targetId) + " is nu gesaboteerd.");
                    }
                    openAdminPlayerActionsGUI(p, targetId);
                }
                case "Reroll Willekeurige Rol" -> {
                    Role[] allRoles = Role.values();
                    Role newRole = allRoles[random.nextInt(allRoles.length)];
                    playerRoles.put(targetId, newRole);
                    if (targetOnline != null) {
                        refreshPlayerHud(targetOnline);
                        targetOnline.sendMessage(ChatColor.AQUA + "Jouw rol is aangepast door een Admin naar: "
                                + newRole.getTeam().getColor() + newRole.getName());
                    }
                    p.sendMessage(ChatColor.AQUA + "[ADMIN] Nieuwe rol voor " + getNameSafe(targetId) + ": " + newRole.getName());
                    openAdminPlayerActionsGUI(p, targetId);
                }
                case "Teleporteer Naar Huis" -> {
                    PlayerColor c = playerColors.get(targetId);
                    if (targetOnline != null && c != null) {
                        targetOnline.teleport(c.toHouseLocation(getWeerwolvenWorld(targetOnline)));
                        p.sendMessage(ChatColor.AQUA + "[ADMIN] " + targetOnline.getName() + " naar eigen huis geteleporteerd.");
                    }
                }
                case "TP Speler Naar Mij" -> {
                    if (targetOnline != null) {
                        targetOnline.teleport(p.getLocation());
                        p.sendMessage(ChatColor.AQUA + "[ADMIN] " + targetOnline.getName() + " naar jou geteleporteerd.");
                    }
                }
            }
            return;
        }

        if (title.equals("Admin - Fases & Tijd")) {
            if (!isAdmin(p)) return;
            switch (plainName) {
                case "Start Nacht (2m)" -> { if (!gameActive) startGame(p); switchToNight(); openAdminTimeFlowGUI(p); }
                case "Start Terug naar Huis (30s)" -> { if (gameActive) switchToReturnHomePhase(); openAdminTimeFlowGUI(p); }
                case "Start Dag Kletsen (1,5m)" -> { if (!gameActive) startGame(p); switchToDayChatting(); openAdminTimeFlowGUI(p); }
                case "Start Dag Vergaderen (1,5m)" -> { if (gameActive) switchToDayMeeting(); openAdminTimeFlowGUI(p); }
                case "Start Stemmen (30s)" -> { if (gameActive) switchToDayVoting(); openAdminTimeFlowGUI(p); }
                case "Start Stembus (15s)" -> { if (gameActive) startBallotWait(); openAdminTimeFlowGUI(p); }
                case "Start Rechtbank Speech (2m)" -> { if (gameActive) startCourtSpeech(); openAdminTimeFlowGUI(p); }
                case "Start Verdict Stemming" -> { if (gameActive) startVerdictVoting(); openAdminTimeFlowGUI(p); }
                case "+30 Seconden" -> { secondsLeft += 30; p.sendMessage(ChatColor.AQUA + "[ADMIN] +30s toegevoegd."); openAdminTimeFlowGUI(p); }
                case "-30 Seconden" -> { secondsLeft = Math.max(1, secondsLeft - 30); p.sendMessage(ChatColor.AQUA + "[ADMIN] -30s aangepast."); openAdminTimeFlowGUI(p); }
                case "Dag +1" -> { dayCounter++; refreshAllHuds(); p.sendMessage(ChatColor.AQUA + "[ADMIN] Dag is nu " + dayCounter + "."); openAdminTimeFlowGUI(p); }
                case "Dag -1" -> { dayCounter = Math.max(1, dayCounter - 1); refreshAllHuds(); p.sendMessage(ChatColor.AQUA + "[ADMIN] Dag is nu " + dayCounter + "."); openAdminTimeFlowGUI(p); }
                case "Hervat Timer", "Pauzeer Timer" -> { timerPaused = !timerPaused; openAdminTimeFlowGUI(p); }
                case "Volgende Fase Nu" -> {
                    if (gameActive) {
                        secondsLeft = 1;
                        p.sendMessage(ChatColor.AQUA + "[ADMIN] Schakelt door naar de volgende fase...");
                    }
                    openAdminTimeFlowGUI(p);
                }
            }
            return;
        }

        if (title.equals("Admin - Wereld & Chat")) {
            if (!isAdmin(p)) return;
            switch (plainName) {
                case "Alle Levende Spelers -> Kampvuur" -> {
                    for (UUID id : alivePlayers) {
                        Player pl = Bukkit.getPlayer(id);
                        if (pl != null && !isPlayerEliminatedOrDead(pl)) pl.teleport(p.getLocation());
                    }
                    sendAliveMessage(ChatColor.AQUA + "Alle levende spelers zijn naar het kampvuur gebracht.");
                }
                case "Alle Levende Spelers -> Huis" -> {
                    for (UUID id : alivePlayers) {
                        Player pl = Bukkit.getPlayer(id);
                        PlayerColor c = playerColors.get(id);
                        if (pl != null && !isPlayerEliminatedOrDead(pl) && c != null) {
                            pl.teleport(c.toHouseLocation(getWeerwolvenWorld(pl)));
                        }
                    }
                    sendAliveMessage(ChatColor.AQUA + "Alle levende spelers zijn naar hun huis geteleporteerd.");
                }
                case "Mute Globale Chat", "Unmute Globale Chat" -> {
                    globalChatMuted = !globalChatMuted;
                    Bukkit.broadcastMessage(ChatColor.AQUA + (globalChatMuted
                            ? "De chat is tijdelijk op mute gezet door een Admin."
                            : "De chat is weer opengezet door een Admin."));
                    openAdminWorldChatGUI(p);
                }
                case "Verberg Namen Boven Hoofden" -> {
                    setNameTagsHidden(true);
                    p.sendMessage(ChatColor.AQUA + "[ADMIN] Namen boven hoofden zijn nu verborgen.");
                }
                case "Toon Namen Boven Hoofden" -> {
                    setNameTagsHidden(false);
                    p.sendMessage(ChatColor.AQUA + "[ADMIN] Namen boven hoofden zijn weer zichtbaar.");
                }
            }
            return;
        }

        if (title.equals("Admin - Noodacties & Win")) {
            if (!isAdmin(p)) return;
            switch (plainName) {
                case "Forceer Win: Team Goed" -> { p.closeInventory(); endGame(ChatColor.GREEN + "Team Goed wint het potje (geforceerd door Admin)!"); }
                case "Forceer Win: Team Slecht" -> { p.closeInventory(); endGame(ChatColor.RED + "Team Slecht wint het potje (geforceerd door Admin)!"); }
                case "Print Alle Rollen in Chat" -> {
                    p.closeInventory();
                    p.sendMessage(ChatColor.AQUA + "=== ALLE ROLLEN IN HET POTJE ===");
                    for (UUID id : playerColors.keySet()) {
                        Role r = playerRoles.get(id);
                        PlayerColor c = playerColors.get(id);
                        String status = alivePlayers.contains(id) && !nightKilledPlayers.contains(id) ? "Levend" : "Dood/Uit";
                        p.sendMessage(ChatColor.WHITE + "- " + getNameSafe(id)
                                + ChatColor.GRAY + " | Rol: " + (r != null ? r.getTeam().getColor() + r.getName() : "Geen")
                                + ChatColor.GRAY + " | Kleur: " + (c != null ? c.getChatColor() + c.getDisplayName() : "Geen")
                                + ChatColor.GRAY + " | " + status);
                    }
                }
                case "Nieuw Potje Starten" -> { p.closeInventory(); startGame(p); }
            }
            return;
        }

        if (title.equals("Admin Control Panel")) {
            if (!isAdmin(p)) return;

            switch (plainName) {
                case "Spelers & Rollen" -> openAdminRolesOverviewGUI(p);
                case "Healen & Herstellen" -> openAdminHealMenuGUI(p);
                case "Fases & Tijd" -> openAdminTimeFlowGUI(p);
                case "Wereld & Chat" -> openAdminWorldChatGUI(p);
                case "Noodacties & Win" -> openAdminEmergencyGUI(p);
                case "Hervat Timer", "Pauzeer Timer" -> { timerPaused = !timerPaused; openAdminControlPanel(p); }
                case "Stop Potje" -> { p.closeInventory(); endGame(ChatColor.AQUA + "Potje gestopt door Admin."); }
            }
            return;
        }

        if (title.startsWith("Verdict:")) {
            if (!gameActive || currentStage != Stage.VERDICT_STEMMING) return;
            if (isPlayerEliminatedOrDead(p)) {
                p.closeInventory();
                return;
            }
            if (accusedPlayerId != null && p.getUniqueId().equals(accusedPlayerId)) {
                p.closeInventory();
                return;
            }
            if (plainName.equals("SCHULDIG")) {
                verdictVotes.put(p.getUniqueId(), true);
                p.sendMessage(ChatColor.AQUA + "Gestemd op SCHULDIG.");
                p.closeInventory();
            } else if (plainName.equals("ONSCHULDIG")) {
                verdictVotes.put(p.getUniqueId(), false);
                p.sendMessage(ChatColor.AQUA + "Gestemd op ONSCHULDIG.");
                p.closeInventory();
            }
        }
    }

    @EventHandler
    public void onChat(AsyncPlayerChatEvent event) {
        if (!gameActive) return;
        Player sender = event.getPlayer();
        UUID senderId = sender.getUniqueId();

        if (globalChatMuted && !isAdmin(sender)) {
            event.setCancelled(true);
            sender.sendMessage(ChatColor.RED + "De chat is momenteel gedempt door een Admin.");
            return;
        }

        if (sabotagedPlayers.contains(senderId)) {
            event.setCancelled(true);
            sender.sendMessage(ChatColor.RED + "Je bent gesaboteerd door de Saboteur en kunt niet praten.");
            return;
        }

        if (!alivePlayers.contains(senderId) || nightKilledPlayers.contains(senderId)) {
            event.setCancelled(true);
            sender.sendMessage(ChatColor.GRAY + "Uitgeschakelde spelers kunnen niet praten.");
        }
    }
}
