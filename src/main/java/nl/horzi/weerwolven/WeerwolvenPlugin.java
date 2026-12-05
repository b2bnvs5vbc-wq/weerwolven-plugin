package nl.horzi.weerwolven;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Sound;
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
import org.bukkit.inventory.meta.BookMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;

public class WeerwolvenPlugin extends JavaPlugin implements Listener, CommandExecutor {

    public enum Phase {
        NACHT("Nacht"),
        DAG("Dag");

        private final String label;

        Phase(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }
    }

    public enum Role {
        DORPELING("Dorpeling", "Goed", "Standaard rol zonder speciale krachten. Zoek samen de weerwolven."),
        DOKTER("Dokter", "Goed", "Kan 1x per spel een dode speler genezen (/ww genees <speler>)."),
        BURGEMEESTER("Burgemeester", "Goed", "Beslist bij gelijkspel en heeft extra invloed bij stemmingen."),
        RAAF("Raaf", "Goed", "Kiest elke ronde 1 speler (/ww raaf <speler>) die +2 stemmen tegen krijgt."),
        OMA("Oma", "Goed", "Bezoekt 's nachts iemand (/ww oma <speler>). Wolf bezoeken = dood; thuis veilig."),
        NAR("Nar", "Goed/Solo", "Speelt solo en wint direct als hij overdag wordt weggestemd."),
        BUILDER("Builder", "Goed", "Beschermt zichzelf of een speler (/ww bouw <speler>) tegen 1 aanval."),
        WEERWOLF("Weerwolf", "Slecht", "Doodt elke nacht 1 speler en werkt samen met andere wolven."),
        PRAATWOLF("Praatwolf", "Slecht", "Weerwolf die elke ronde een geheim woord moet gebruiken zonder op te vallen."),
        OPPERWOLF("Opperwolf", "Slecht", "Leider van de wolven; kan 1x per spel iemand bijten (/ww bijt <speler>)."),
        CREEPER("Creeper", "Neutraal", "Neemt bij uitschakeling iemand mee ('BOEM!')."),
        KILLER("Killer", "Neutraal", "Krijgt een doelwit en wint meteen als dat doelwit wordt weggestemd."),
        SABOTEUR("Saboteur", "Neutraal", "Kiest elke ronde iemand (/ww saboteer <speler>) die niet mag praten of stemmen."),
        CUPIDO("Cupido", "Neutraal", "Koppelt 2 spelers (/ww koppel <p1> <p2>); als één sterft, sterft de ander ook.");

        private final String name;
        private final String team;
        private final String description;

        Role(String name, String team, String description) {
            this.name = name;
            this.team = team;
            this.description = description;
        }

        public String getName() { return name; }
        public String getTeam() { return team; }
        public String getDescription() { return description; }
    }

    private final Map<UUID, Role> playerRoles = new HashMap<>();
    private final Set<UUID> alivePlayers = new HashSet<>();
    private final Map<UUID, UUID> votes = new HashMap<>();
    private final Set<UUID> skippedVotes = new HashSet<>();
    private final Set<UUID> sabotagedPlayers = new HashSet<>();
    private final Map<UUID, UUID> coupledPlayers = new HashMap<>();
    private final Map<UUID, UUID> killerTargets = new HashMap<>();
    private final Map<UUID, String> praatwolfWords = new HashMap<>();
    private final Set<UUID> doctorUsed = new HashSet<>();
    private final Set<UUID> opperwolfUsed = new HashSet<>();
    private final Map<UUID, Integer> extraVotes = new HashMap<>();
    private final Set<UUID> protectedPlayers = new HashSet<>();

    private boolean gameActive = false;
    private Phase currentPhase = Phase.NACHT;
    private int dayCounter = 1;
    private int secondsLeft = 60;
    private BukkitTask cycleTask;

    @Override
    public void onEnable() {
        getServer().getPluginManager().registerEvents(this, this);
        Objects.requireNonNull(getCommand("ww")).setExecutor(this);
        getLogger().info("Weerwolven plugin 1.1.0 ingeschakeld.");
    }

    @Override
    public void onDisable() {
        stopCycleTask();
    }

    private void stopCycleTask() {
        if (cycleTask != null) {
            cycleTask.cancel();
            cycleTask = null;
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage(ChatColor.RED + "Alleen spelers kunnen dit commando gebruiken.");
            return true;
        }

        if (args.length == 0 || args[0].equalsIgnoreCase("help") || args[0].equalsIgnoreCase("gui")) {
            openMainGUI(p);
            return true;
        }

        String sub = args[0].toLowerCase();

        switch (sub) {
            case "start" -> {
                startGame(p);
                return true;
            }
            case "fase" -> {
                if (!gameActive) {
                    p.sendMessage(ChatColor.RED + "Er is nu geen actief potje.");
                    return true;
                }
                if (currentPhase == Phase.NACHT) {
                    switchToDay();
                } else {
                    finishVotingAndSwitchToNight();
                }
                return true;
            }
            case "stem" -> {
                if (!checkCanVote(p)) return true;
                if (args.length < 2) {
                    p.sendMessage(ChatColor.RED + "Gebruik: /ww stem <speler>");
                    return true;
                }
                Player target = Bukkit.getPlayer(args[1]);
                if (target == null || !alivePlayers.contains(target.getUniqueId())) {
                    p.sendMessage(ChatColor.RED + "Ongeldige of niet-levende speler.");
                    return true;
                }
                skippedVotes.remove(p.getUniqueId());
                votes.put(p.getUniqueId(), target.getUniqueId());
                giveVoteBook(p, target.getName());
                p.sendMessage(ChatColor.GREEN + "Je stem op " + target.getName() + " is vastgelegd in je boekje.");
                checkAllVotedEarly();
                return true;
            }
            case "skip" -> {
                if (!checkCanVote(p)) return true;
                votes.remove(p.getUniqueId());
                skippedVotes.add(p.getUniqueId());
                giveVoteBook(p, "Skip (Geen stem)");
                p.sendMessage(ChatColor.YELLOW + "Je hebt gekozen voor skip (/ww skip).");
                checkAllVotedEarly();
                return true;
            }
            case "genees" -> {
                if (!hasRole(p, Role.DOKTER)) return true;
                if (doctorUsed.contains(p.getUniqueId())) {
                    p.sendMessage(ChatColor.RED + "Je hebt je genezing al gebruikt dit potje.");
                    return true;
                }
                Player target = getTargetPlayer(p, args);
                if (target == null) return true;
                doctorUsed.add(p.getUniqueId());
                revivePlayer(target);
                p.sendMessage(ChatColor.GREEN + "Je hebt " + target.getName() + " tot leven gewekt!");
                return true;
            }
            case "raaf" -> {
                if (!hasRole(p, Role.RAAF)) return true;
                Player target = getTargetPlayer(p, args);
                if (target == null) return true;
                extraVotes.put(target.getUniqueId(), extraVotes.getOrDefault(target.getUniqueId(), 0) + 2);
                p.sendMessage(ChatColor.GREEN + target.getName() + " krijgt deze ronde +2 extra stemmen tegen.");
                return true;
            }
            case "oma" -> {
                if (!hasRole(p, Role.OMA)) return true;
                Player target = getTargetPlayer(p, args);
                if (target == null) return true;
                Role targetRole = playerRoles.get(target.getUniqueId());
                if (targetRole == Role.WEERWOLF || targetRole == Role.PRAATWOLF || targetRole == Role.OPPERWOLF) {
                    eliminatePlayer(target.getUniqueId(), p.getName() + " (Oma bezocht een weerwolf)", false);
                } else {
                    p.sendMessage(ChatColor.AQUA + "Je hebt " + target.getName() + " bezocht. Geen weerwolf aangetroffen.");
                }
                return true;
            }
            case "bouw" -> {
                if (!hasRole(p, Role.BUILDER)) return true;
                Player target = args.length >= 2 ? Bukkit.getPlayer(args[1]) : p;
                if (target == null) {
                    p.sendMessage(ChatColor.RED + "Speler niet gevonden.");
                    return true;
                }
                protectedPlayers.add(target.getUniqueId());
                p.sendMessage(ChatColor.GREEN + "Je hebt bescherming gebouwd voor " + target.getName() + ".");
                return true;
            }
            case "bijt" -> {
                if (!hasRole(p, Role.OPPERWOLF)) return true;
                if (opperwolfUsed.contains(p.getUniqueId())) {
                    p.sendMessage(ChatColor.RED + "Je hebt je beet al gebruikt dit potje.");
                    return true;
                }
                Player target = getTargetPlayer(p, args);
                if (target == null) return true;
                opperwolfUsed.add(p.getUniqueId());
                playerRoles.put(target.getUniqueId(), Role.WEERWOLF);
                target.sendMessage(ChatColor.RED + "De Opperwolf heeft je gebeten! Je bent nu een Weerwolf.");
                p.sendMessage(ChatColor.GREEN + "Je hebt " + target.getName() + " tot Weerwolf bekeerd.");
                return true;
            }
            case "saboteer" -> {
                if (!hasRole(p, Role.SABOTEUR)) return true;
                Player target = getTargetPlayer(p, args);
                if (target == null) return true;
                sabotagedPlayers.add(target.getUniqueId());
                p.sendMessage(ChatColor.GREEN + target.getName() + " is gesaboteerd en kan deze ronde niet praten of stemmen.");
                target.sendMessage(ChatColor.RED + "Je bent gesaboteerd! Je mag deze ronde niet praten en niet stemmen.");
                return true;
            }
            case "koppel" -> {
                if (!hasRole(p, Role.CUPIDO)) return true;
                if (args.length < 3) {
                    p.sendMessage(ChatColor.RED + "Gebruik: /ww koppel <speler1> <speler2>");
                    return true;
                }
                Player p1 = Bukkit.getPlayer(args[1]);
                Player p2 = Bukkit.getPlayer(args[2]);
                if (p1 == null || p2 == null || p1.equals(p2)) {
                    p.sendMessage(ChatColor.RED + "Kies twee verschillende online spelers.");
                    return true;
                }
                coupledPlayers.put(p1.getUniqueId(), p2.getUniqueId());
                coupledPlayers.put(p2.getUniqueId(), p1.getUniqueId());
                p1.sendMessage(ChatColor.LIGHT_PURPLE + "Cupido heeft jou gekoppeld aan " + p2.getName() + ".");
                p2.sendMessage(ChatColor.LIGHT_PURPLE + "Cupido heeft jou gekoppeld aan " + p1.getName() + ".");
                p.sendMessage(ChatColor.GREEN + "Je hebt " + p1.getName() + " en " + p2.getName() + " gekoppeld.");
                return true;
            }
            default -> {
                p.sendMessage(ChatColor.RED + "Onbekend commando. Gebruik /ww help.");
                return true;
            }
        }
    }

    private boolean checkCanVote(Player p) {
        if (!gameActive) {
            p.sendMessage(ChatColor.RED + "Er is nu geen actief potje Weerwolven.");
            return false;
        }
        if (currentPhase != Phase.DAG) {
            p.sendMessage(ChatColor.RED + "Stemmen kan alleen overdag tijdens de Dag-fase.");
            return false;
        }
        if (!alivePlayers.contains(p.getUniqueId())) {
            p.sendMessage(ChatColor.RED + "Als uitgeschakelde speler kun je niet stemmen.");
            return false;
        }
        if (sabotagedPlayers.contains(p.getUniqueId())) {
            p.sendMessage(ChatColor.RED + "Je bent gesaboteerd en mag deze ronde niet stemmen!");
            return false;
        }
        return true;
    }

    private boolean hasRole(Player p, Role expected) {
        if (!gameActive) {
            p.sendMessage(ChatColor.RED + "Het spel is nog niet gestart.");
            return false;
        }
        Role actual = playerRoles.get(p.getUniqueId());
        if (actual != expected) {
            p.sendMessage(ChatColor.RED + "Alleen de " + expected.getName() + " kan dit commando gebruiken.");
            return false;
        }
        return true;
    }

    private Player getTargetPlayer(Player sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(ChatColor.RED + "Geef een spelersnaam op.");
            return null;
        }
        Player target = Bukkit.getPlayer(args[1]);
        if (target == null) {
            sender.sendMessage(ChatColor.RED + "Speler niet gevonden.");
        }
        return target;
    }

    private void startGame(Player starter) {
        List<Player> online = new ArrayList<>(Bukkit.getOnlinePlayers());
        if (online.size() < 2) {
            starter.sendMessage(ChatColor.RED + "Er zijn minimaal 2 spelers nodig om te starten.");
            return;
        }

        stopCycleTask();
        gameActive = true;
        dayCounter = 1;
        playerRoles.clear();
        alivePlayers.clear();
        votes.clear();
        skippedVotes.clear();
        sabotagedPlayers.clear();
        coupledPlayers.clear();
        killerTargets.clear();
        praatwolfWords.clear();
        doctorUsed.clear();
        opperwolfUsed.clear();
        extraVotes.clear();
        protectedPlayers.clear();

        List<Role> rolesPool = new ArrayList<>(Arrays.asList(Role.values()));
        Collections.shuffle(rolesPool);
        Collections.shuffle(online);

        String[] secretWords = {"maanlicht", "schaduw", "mist", "klokslag", "spiegel", "fluister"};

        for (int i = 0; i < online.size(); i++) {
            Player p = online.get(i);
            Role role = rolesPool.get(i % rolesPool.size());
            playerRoles.put(p.getUniqueId(), role);
            alivePlayers.add(p.getUniqueId());
            p.setGameMode(GameMode.SURVIVAL);

            p.sendMessage(ChatColor.GOLD + "=== WEERWOLVEN VAN WAKKERDAM ===");
            p.sendMessage(ChatColor.YELLOW + "Jouw rol: " + ChatColor.WHITE + role.getName() + ChatColor.GRAY + " (" + role.getTeam() + ")");
            p.sendMessage(ChatColor.GRAY + role.getDescription());

            if (role == Role.PRAATWOLF) {
                String word = secretWords[i % secretWords.length];
                praatwolfWords.put(p.getUniqueId(), word);
                p.sendMessage(ChatColor.RED + "Jouw geheime woord deze ronde: " + ChatColor.BOLD + word);
            }
            p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.0f);
        }

        for (Player p : online) {
            if (playerRoles.get(p.getUniqueId()) == Role.KILLER) {
                online.stream()
                        .filter(other -> !other.equals(p))
                        .findFirst()
                        .ifPresent(target -> {
                            killerTargets.put(p.getUniqueId(), target.getUniqueId());
                            p.sendMessage(ChatColor.DARK_PURPLE + "Jouw doelwit als Killer is: " + target.getName());
                        });
            }
        }

        Bukkit.broadcastMessage(ChatColor.GREEN + "Weerwolven is gestart! Open /ww help voor rollen, stemmen en spelverloop.");
        switchToNight();
    }

    private void switchToNight() {
        currentPhase = Phase.NACHT;
        secondsLeft = 45;
        sabotagedPlayers.clear();
        votes.clear();
        skippedVotes.clear();

        for (UUID id : alivePlayers) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) {
                p.getWorld().setTime(14000L);
            }
        }

        Bukkit.broadcastMessage(ChatColor.DARK_BLUE + "=== NACHT " + dayCounter + " ===");
        Bukkit.broadcastMessage(ChatColor.GRAY + "De nacht valt. Speciale rollen kunnen nu hun actie uitvoeren (" + secondsLeft + "s).");
        startTimer();
    }

    private void switchToDay() {
        currentPhase = Phase.DAG;
        secondsLeft = 90;
        votes.clear();
        skippedVotes.clear();

        for (UUID id : alivePlayers) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) {
                p.getWorld().setTime(1000L);
            }
        }

        Bukkit.broadcastMessage(ChatColor.GOLD + "=== DAG " + dayCounter + " ===");
        Bukkit.broadcastMessage(ChatColor.YELLOW + "De dag breekt aan! Overleg en stem met /ww stem <speler> of /ww skip (" + secondsLeft + "s).");
        startTimer();
    }

    private void startTimer() {
        stopCycleTask();
        cycleTask = Bukkit.getScheduler().runTaskTimer(this, () -> {
            if (!gameActive) {
                stopCycleTask();
                return;
            }
            if (secondsLeft == 15 || secondsLeft == 5) {
                Bukkit.broadcastMessage(ChatColor.YELLOW + "Nog " + secondsLeft + " seconden in de " + currentPhase.getLabel() + "-fase.");
            }
            secondsLeft--;
            if (secondsLeft <= 0) {
                stopCycleTask();
                if (currentPhase == Phase.NACHT) {
                    switchToDay();
                } else {
                    finishVotingAndSwitchToNight();
                }
            }
        }, 20L, 20L);
    }

    private void checkAllVotedEarly() {
        if (!gameActive || currentPhase != Phase.DAG) return;
        long eligibleCount = alivePlayers.stream()
                .filter(id -> !sabotagedPlayers.contains(id))
                .count();
        long castCount = votes.size() + skippedVotes.size();
        if (eligibleCount > 0 && castCount >= eligibleCount) {
            Bukkit.broadcastMessage(ChatColor.GREEN + "Alle stemmen zijn binnen! De stemming wordt direct afgerond.");
            stopCycleTask();
            finishVotingAndSwitchToNight();
        }
    }

    private void finishVotingAndSwitchToNight() {
        if (!gameActive) return;

        Map<UUID, Integer> tally = new HashMap<>();
        for (Map.Entry<UUID, UUID> entry : votes.entrySet()) {
            UUID voterId = entry.getKey();
            UUID targetId = entry.getValue();
            int weight = 1;
            if (playerRoles.get(voterId) == Role.BURGEMEESTER) {
                weight = 2;
            }
            tally.put(targetId, tally.getOrDefault(targetId, 0) + weight);
        }

        for (Map.Entry<UUID, Integer> extra : extraVotes.entrySet()) {
            if (alivePlayers.contains(extra.getKey())) {
                tally.put(extra.getKey(), tally.getOrDefault(extra.getKey(), 0) + extra.getValue());
            }
        }
        extraVotes.clear();

        int skipCount = skippedVotes.size();
        int highestVotes = 0;
        List<UUID> topCandidates = new ArrayList<>();

        for (Map.Entry<UUID, Integer> entry : tally.entrySet()) {
            int count = entry.getValue();
            if (count > highestVotes) {
                highestVotes = count;
                topCandidates.clear();
                topCandidates.add(entry.getKey());
            } else if (count == highestVotes && count > 0) {
                topCandidates.add(entry.getKey());
            }
        }

        if (highestVotes == 0 || (skipCount >= highestVotes && topCandidates.size() == 1)) {
            Bukkit.broadcastMessage(ChatColor.AQUA + "Geen speler heeft de meerderheid van de stemmen gekregen. Niemand is weggestemd.");
        } else if (topCandidates.size() > 1) {
            UUID chosen = breakTieWithBurgemeester(topCandidates);
            if (chosen != null) {
                Player p = Bukkit.getPlayer(chosen);
                String name = p != null ? p.getName() : "Speler";
                Bukkit.broadcastMessage(ChatColor.GOLD + "Gelijkspel! De Burgemeester beslist dat " + name + " wordt weggestemd.");
                eliminatePlayer(chosen, "Weggestemd na beslissing Burgemeester", true);
            } else {
                Bukkit.broadcastMessage(ChatColor.YELLOW + "Gelijkspel bij de stemming! Niemand is weggestemd.");
            }
        } else {
            UUID eliminatedId = topCandidates.get(0);
            Player p = Bukkit.getPlayer(eliminatedId);
            String name = p != null ? p.getName() : "Speler";
            Bukkit.broadcastMessage(ChatColor.RED + name + " krijgt de meeste stemmen (" + highestVotes + ") en wordt weggestemd!");
            eliminatePlayer(eliminatedId, "Weggestemd overdag", true);
        }

        if (gameActive) {
            dayCounter++;
            switchToNight();
        }
    }

    private UUID breakTieWithBurgemeester(List<UUID> tied) {
        for (UUID id : alivePlayers) {
            if (playerRoles.get(id) == Role.BURGEMEESTER) {
                UUID burgemeesterVote = votes.get(id);
                if (burgemeesterVote != null && tied.contains(burgemeesterVote)) {
                    return burgemeesterVote;
                }
            }
        }
        return null;
    }

    private void giveVoteBook(Player p, String choiceText) {
        ItemStack book = new ItemStack(Material.WRITTEN_BOOK);
        BookMeta meta = (BookMeta) book.getItemMeta();
        if (meta != null) {
            meta.setTitle("Je Stem");
            meta.setAuthor("Weerwolven");
            meta.addPage(ChatColor.DARK_RED + "Stembevestiging\n\n" + ChatColor.BLACK + "Je hebt gestemd op:\n" + choiceText);
            book.setItemMeta(meta);
        }
        p.getInventory().addItem(book);
    }

    private void revivePlayer(Player target) {
        alivePlayers.add(target.getUniqueId());
        target.setGameMode(GameMode.SURVIVAL);
        Bukkit.broadcastMessage(ChatColor.GREEN + target.getName() + " is weer tot leven gewekt!");
    }

    private void eliminatePlayer(UUID targetId, String reason, boolean votedOut) {
        if (!alivePlayers.remove(targetId)) return;

        if (protectedPlayers.remove(targetId)) {
            Player protectedPlayer = Bukkit.getPlayer(targetId);
            if (protectedPlayer != null) {
                alivePlayers.add(targetId);
                protectedPlayer.sendMessage(ChatColor.AQUA + "De bescherming van de Builder heeft je gered!");
            }
            return;
        }

        Player target = Bukkit.getPlayer(targetId);
        String name = target != null ? target.getName() : "Speler";
        if (target != null) {
            target.setGameMode(GameMode.SPECTATOR);
            target.sendMessage(ChatColor.RED + "Je bent uitgeschakeld (" + reason + "). Je zit nu in spectator.");
        }
        Bukkit.broadcastMessage(ChatColor.RED + name + " is uitgeschakeld (" + reason + ").");

        Role role = playerRoles.get(targetId);
        if (votedOut && role == Role.NAR) {
            endGame(ChatColor.GOLD + "De Nar (" + name + ") is weggestemd en wint het spel!");
            return;
        }

        if (votedOut) {
            for (Map.Entry<UUID, UUID> entry : killerTargets.entrySet()) {
                if (entry.getValue().equals(targetId) && alivePlayers.contains(entry.getKey())) {
                    Player killer = Bukkit.getPlayer(entry.getKey());
                    String killerName = killer != null ? killer.getName() : "De Killer";
                    endGame(ChatColor.DARK_PURPLE + killerName + " (Killer) heeft zijn doelwit " + name + " laten wegstemmen en wint!");
                    return;
                }
            }
        }

        if (role == Role.CREEPER) {
            Bukkit.broadcastMessage(ChatColor.DARK_RED + "BOEM! De Creeper (" + name + ") ontploft en neemt een speler mee!");
            alivePlayers.stream().findFirst().ifPresent(victimId -> eliminatePlayer(victimId, "Creeper-explosie", false));
        }

        UUID partnerId = coupledPlayers.remove(targetId);
        if (partnerId != null) {
            coupledPlayers.remove(partnerId);
            eliminatePlayer(partnerId, "Gekoppeld aan " + name, false);
        }

        checkWinConditions();
    }

    private void checkWinConditions() {
        if (!gameActive) return;
        int wolves = 0;
        int others = 0;

        for (UUID id : alivePlayers) {
            Role r = playerRoles.get(id);
            if (r == Role.WEERWOLF || r == Role.PRAATWOLF || r == Role.OPPERWOLF) {
                wolves++;
            } else {
                others++;
            }
        }

        if (wolves == 0) {
            endGame(ChatColor.GREEN + "Alle weerwolven zijn uitgeschakeld! De Dorpelingen winnen!");
        } else if (wolves >= others) {
            endGame(ChatColor.RED + "De Weerwolven zijn in de meerderheid of gelijk! De Weerwolven winnen!");
        }
    }

    private void endGame(String message) {
        gameActive = false;
        stopCycleTask();
        Bukkit.broadcastMessage(ChatColor.GOLD + "=================================");
        Bukkit.broadcastMessage(message);
        Bukkit.broadcastMessage(ChatColor.GOLD + "=================================");
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.setGameMode(GameMode.SURVIVAL);
        }
    }

    private ItemStack createStyledItem(Material material, int customModelData, String title, String... lines) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(title);
            if (customModelData > 0) {
                meta.setCustomModelData(customModelData);
            }
            List<String> lore = new ArrayList<>();
            for (String line : lines) {
                lore.add(line);
            }
            meta.setLore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    private void openMainGUI(Player p) {
        Inventory gui = Bukkit.createInventory(null, 27, ChatColor.DARK_GRAY + "Weerwolven - Menu");

        ItemStack filler = createStyledItem(Material.GRAY_STAINED_GLASS_PANE, 0, " ");
        ItemStack border = createStyledItem(Material.BLACK_STAINED_GLASS_PANE, 0, " ");

        for (int i = 0; i < 27; i++) {
            gui.setItem(i, filler);
        }
        gui.setItem(0, border);
        gui.setItem(8, border);
        gui.setItem(18, border);
        gui.setItem(26, border);

        gui.setItem(11, createStyledItem(Material.CLOCK, 1001,
                ChatColor.GOLD + "" + ChatColor.BOLD + "Spelverloop",
                ChatColor.GRAY + "Hoe werken Dag, Nacht, stemmen",
                ChatColor.GRAY + "en winstvoorwaarden?",
                ChatColor.YELLOW + "Klik om te openen"));

        gui.setItem(13, createStyledItem(Material.BONE, 1002,
                ChatColor.RED + "" + ChatColor.BOLD + "Stemmen",
                ChatColor.GRAY + "Stem met /ww stem <speler> of",
                ChatColor.GRAY + "sla over met /ww skip.",
                ChatColor.YELLOW + "Klik om te openen"));

        gui.setItem(15, createStyledItem(Material.BOOK, 1003,
                ChatColor.GREEN + "" + ChatColor.BOLD + "Rollen",
                ChatColor.GRAY + "Bekijk alle 14 rollen, teams",
                ChatColor.GRAY + "en speciale krachten.",
                ChatColor.YELLOW + "Klik om te openen"));

        gui.setItem(22, createStyledItem(Material.BARRIER, 1004,
                ChatColor.RED + "Sluiten",
                ChatColor.GRAY + "Sluit dit menu"));

        p.openInventory(gui);
    }

    private void openRolesGUI(Player p) {
        Inventory gui = Bukkit.createInventory(null, 36, ChatColor.DARK_GRAY + "Weerwolven - Rollen");

        ItemStack filler = createStyledItem(Material.GRAY_STAINED_GLASS_PANE, 0, " ");
        for (int i = 0; i < 36; i++) {
            gui.setItem(i, filler);
        }

        int slot = 0;
        for (Role role : Role.values()) {
            if (slot >= 27) break;
            ChatColor color = role.getTeam().startsWith("Goed") ? ChatColor.GREEN
                    : (role.getTeam().equals("Slecht") ? ChatColor.RED : ChatColor.GOLD);

            gui.setItem(slot++, createStyledItem(Material.PAPER, 2000 + slot,
                    color + "" + ChatColor.BOLD + role.getName(),
                    ChatColor.GRAY + "Team: " + color + role.getTeam(),
                    ChatColor.WHITE + role.getDescription()));
        }

        gui.setItem(31, createStyledItem(Material.ARROW, 1005,
                ChatColor.YELLOW + "Terug naar Menu",
                ChatColor.GRAY + "Ga terug naar het hoofdmenu"));

        p.openInventory(gui);
    }

    private void openVotingGuideGUI(Player p) {
        Inventory gui = Bukkit.createInventory(null, 27, ChatColor.DARK_GRAY + "Weerwolven - Stemmen");

        ItemStack filler = createStyledItem(Material.GRAY_STAINED_GLASS_PANE, 0, " ");
        for (int i = 0; i < 27; i++) {
            gui.setItem(i, filler);
        }

        gui.setItem(11, createStyledItem(Material.WRITTEN_BOOK, 1006,
                ChatColor.GREEN + "Stemmen met /ww stem <naam>",
                ChatColor.GRAY + "Breng overdag je stem uit op een speler.",
                ChatColor.GRAY + "Je krijgt direct een boekje ter bevestiging."));

        gui.setItem(15, createStyledItem(Material.REDSTONE_TORCH, 1007,
                ChatColor.RED + "Overslaan met /ww skip",
                ChatColor.GRAY + "Gebruik /ww skip als je niemand wilt wegstemmen.",
                ChatColor.GRAY + "Gesaboteerde spelers kunnen niet stemmen."));

        gui.setItem(22, createStyledItem(Material.ARROW, 1005,
                ChatColor.YELLOW + "Terug naar Menu",
                ChatColor.GRAY + "Ga terug naar het hoofdmenu"));

        p.openInventory(gui);
    }

    private void openGameFlowGUI(Player p) {
        Inventory gui = Bukkit.createInventory(null, 27, ChatColor.DARK_GRAY + "Weerwolven - Spelverloop");

        ItemStack filler = createStyledItem(Material.GRAY_STAINED_GLASS_PANE, 0, " ");
        for (int i = 0; i < 27; i++) {
            gui.setItem(i, filler);
        }

        gui.setItem(10, createStyledItem(Material.ENDER_PEARL, 1008,
                ChatColor.DARK_PURPLE + "1. Rollen & Nacht",
                ChatColor.GRAY + "Iedereen krijgt een rol. 's Nachts",
                ChatColor.GRAY + "voeren rollen hun nachtacties uit."));

        gui.setItem(13, createStyledItem(Material.OAK_SIGN, 1009,
                ChatColor.YELLOW + "2. Overleg & Stemmen",
                ChatColor.GRAY + "Overdag overleg je en stem je met",
                ChatColor.GRAY + "/ww stem <naam> of /ww skip."));

        gui.setItem(16, createStyledItem(Material.COMPASS, 1010,
                ChatColor.GRAY + "3. Uitschakeling & Winst",
                ChatColor.GRAY + "Uitgeschakelde spelers worden spectator",
                ChatColor.GRAY + "en kunnen niet meer met levenden chatten."));

        gui.setItem(22, createStyledItem(Material.ARROW, 1005,
                ChatColor.YELLOW + "Terug naar Menu",
                ChatColor.GRAY + "Ga terug naar het hoofdmenu"));

        p.openInventory(gui);
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        String title = ChatColor.stripColor(event.getView().getTitle());
        if (!title.startsWith("Weerwolven - ")) return;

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

        if (title.equals("Weerwolven - Menu")) {
            switch (plainName) {
                case "Spelverloop" -> openGameFlowGUI(p);
                case "Stemmen" -> openVotingGuideGUI(p);
                case "Rollen" -> openRolesGUI(p);
            }
        }
    }

    @EventHandler
    public void onChat(AsyncPlayerChatEvent event) {
        if (!gameActive) return;
        Player sender = event.getPlayer();
        UUID senderId = sender.getUniqueId();

        if (sabotagedPlayers.contains(senderId)) {
            event.setCancelled(true);
            sender.sendMessage(ChatColor.RED + "Je bent gesaboteerd en mag deze ronde niet praten.");
            return;
        }

        if (!alivePlayers.contains(senderId)) {
            event.setCancelled(true);
            sender.sendMessage(ChatColor.GRAY + "Uitgeschakelde spelers kunnen niet met levende spelers chatten.");
        }
    }
}
