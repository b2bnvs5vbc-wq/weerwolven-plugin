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

    public enum Stage {
        GEEN("Geen"),
        NACHT("Nacht"),
        DAG_STEMMEN("Dag & Stemmen"),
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
        DORPELING("Dorpeling", TeamType.GOED, "Standaard dorpeling. Zoek samen de weerwolven en stem overdag."),
        DOKTER("Dokter", TeamType.GOED, "Kan 1x per spel een dode speler genezen (/ww genees <speler>)."),
        BURGEMEESTER("Burgemeester", TeamType.GOED, "Heeft extra stemgewicht en beslist bij gelijkspel."),
        RAAF("Raaf", TeamType.GOED, "Kiest een speler (/ww raaf <speler>) die +2 extra stemmen tegen krijgt."),
        OMA("Oma", TeamType.GOED, "Bezoekt 's nachts iemand (/ww oma <speler>). Wolf bezoeken = dood."),
        NAR("Nar", TeamType.GOED, "Wil overdag worden weggestemd om zelf te winnen."),
        BUILDER("Builder", TeamType.GOED, "Beschermt een speler (/ww bouw <speler>) tegen 1 uitschakeling."),

        WEERWOLF("Weerwolf", TeamType.SLECHT, "Doodt 's nachts mee en werkt samen met andere wolven."),
        PRAATWOLF("Praatwolf", TeamType.SLECHT, "Weerwolf met een geheim woord dat je slim gebruikt in de chat."),
        OPPERWOLF("Opperwolf", TeamType.SLECHT, "Leider van de wolven; kan 1x per spel iemand bijten (/ww bijt <speler>)."),

        CREEPER("Creeper", TeamType.NEUTRAAL, "Neemt bij uitschakeling een speler mee ('BOEM!')."),
        KILLER("Killer", TeamType.NEUTRAAL, "Wint direct als zijn doelwit wordt weggestemd."),
        SABOTEUR("Saboteur", TeamType.NEUTRAAL, "Kiest een speler (/ww saboteer <speler>) die niet kan praten of stemmen."),
        CUPIDO("Cupido", TeamType.NEUTRAAL, "Koppelt 2 spelers (/ww koppel <p1> <p2>); als één sterft, sterft de ander ook.");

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

    // Verdict stemming: true = schuldig, false = onschuldig
    private final Map<UUID, Boolean> verdictVotes = new HashMap<>();
    private UUID accusedPlayerId = null;
    private String accusedDisplayName = null;

    private boolean gameActive = false;
    private boolean timerPaused = false;
    private Stage currentStage = Stage.GEEN;
    private int dayCounter = 1;
    private int secondsLeft = 0;
    private BukkitTask cycleTask;

    private final Random random = new Random();

    @Override
    public void onEnable() {
        getServer().getPluginManager().registerEvents(this, this);
        Objects.requireNonNull(getCommand("ww")).setExecutor(this);
        getLogger().info("Wolvennacht in MineStad ingeschakeld.");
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

    private void sendCommandsOverview(Player p) {
        p.sendMessage(ChatColor.AQUA + "=== Wolvennacht in MineStad - Commando's ===");
        p.sendMessage(ChatColor.AQUA + "/ww " + ChatColor.WHITE + "- Toon dit commando-overzicht");
        p.sendMessage(ChatColor.AQUA + "/ww menu " + ChatColor.WHITE + "- Open het lichtblauwe hoofdmenu");
        p.sendMessage(ChatColor.AQUA + "/ww stem <speler> " + ChatColor.WHITE + "- Breng overdag je stem uit (met stemboekje)");
        p.sendMessage(ChatColor.AQUA + "/ww skip " + ChatColor.WHITE + "- Sla je stem overdag over");
        p.sendMessage(ChatColor.AQUA + "/ww start " + ChatColor.WHITE + "- Start een potje Wolvennacht in MineStad");
        p.sendMessage(ChatColor.AQUA + "/ww stop " + ChatColor.WHITE + "- Stop het actieve potje");
        p.sendMessage(ChatColor.AQUA + "/ww admin " + ChatColor.WHITE + "- Open het Admin Panel");
        p.sendMessage(ChatColor.AQUA + "/ww genees <speler> " + ChatColor.GRAY + "(Dokter - 1x per spel)");
        p.sendMessage(ChatColor.AQUA + "/ww raaf <speler> " + ChatColor.GRAY + "(Raaf - +2 stemmen tegen)");
        p.sendMessage(ChatColor.AQUA + "/ww oma <speler> " + ChatColor.GRAY + "(Oma - bezoek 's nachts)");
        p.sendMessage(ChatColor.AQUA + "/ww bouw <speler> " + ChatColor.GRAY + "(Builder - bescherming)");
        p.sendMessage(ChatColor.AQUA + "/ww bijt <speler> " + ChatColor.GRAY + "(Opperwolf - 1x per spel)");
        p.sendMessage(ChatColor.AQUA + "/ww saboteer <speler> " + ChatColor.GRAY + "(Saboteur - blokkeer praten/stemmen)");
        p.sendMessage(ChatColor.AQUA + "/ww koppel <p1> <p2> " + ChatColor.GRAY + "(Cupido - koppel 2 spelers)");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage(ChatColor.RED + "Alleen spelers kunnen dit commando gebruiken.");
            return true;
        }

        if (args.length == 0) {
            sendCommandsOverview(p);
            return true;
        }

        String sub = args[0].toLowerCase();

        switch (sub) {
            case "help", "menu", "gui" -> {
                openMainGUI(p);
                return true;
            }
            case "admin" -> {
                if (!p.isOp() && !p.hasPermission("weerwolven.admin")) {
                    p.sendMessage(ChatColor.RED + "Je hebt geen toegang tot het Admin Panel.");
                    return true;
                }
                openAdminGUI(p);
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
                endGame(ChatColor.AQUA + "Het potje Wolvennacht in MineStad is gestopt door " + p.getName() + ".");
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
                    p.sendMessage(ChatColor.RED + "Ongeldige of niet-levende speler.");
                    return true;
                }
                skippedVotes.remove(p.getUniqueId());
                votes.put(p.getUniqueId(), target.getUniqueId());
                giveVoteBook(p, target.getName());
                p.sendMessage(ChatColor.AQUA + "Je stem op " + ChatColor.WHITE + target.getName() + ChatColor.AQUA + " is vastgelegd in je stemboekje.");
                checkAllVotesInEarly();
                return true;
            }
            case "skip" -> {
                if (!checkCanVote(p)) return true;
                votes.remove(p.getUniqueId());
                skippedVotes.add(p.getUniqueId());
                giveVoteBook(p, "Skip (Geen stem)");
                p.sendMessage(ChatColor.AQUA + "Je hebt gekozen voor skip (/ww skip). Je stemboekje is bijgewerkt.");
                checkAllVotesInEarly();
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
                p.sendMessage(ChatColor.AQUA + "Je hebt " + target.getName() + " tot leven gewekt.");
                return true;
            }
            case "raaf" -> {
                if (!hasRole(p, Role.RAAF)) return true;
                Player target = getTargetPlayer(p, args);
                if (target == null) return true;
                extraVotes.put(target.getUniqueId(), extraVotes.getOrDefault(target.getUniqueId(), 0) + 2);
                p.sendMessage(ChatColor.AQUA + target.getName() + " krijgt deze ronde +2 extra stemmen tegen.");
                return true;
            }
            case "oma" -> {
                if (!hasRole(p, Role.OMA)) return true;
                Player target = getTargetPlayer(p, args);
                if (target == null) return true;
                Role targetRole = playerRoles.get(target.getUniqueId());
                if (targetRole != null && targetRole.getTeam() == TeamType.SLECHT) {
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
                p.sendMessage(ChatColor.AQUA + "Je hebt bescherming gebouwd voor " + target.getName() + ".");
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
                target.sendMessage(ChatColor.AQUA + "De Opperwolf heeft je gebeten! Je bent nu een Weerwolf.");
                p.sendMessage(ChatColor.AQUA + "Je hebt " + target.getName() + " tot Weerwolf bekeerd.");
                return true;
            }
            case "saboteer" -> {
                if (!hasRole(p, Role.SABOTEUR)) return true;
                Player target = getTargetPlayer(p, args);
                if (target == null) return true;
                sabotagedPlayers.add(target.getUniqueId());
                p.sendMessage(ChatColor.AQUA + target.getName() + " is gesaboteerd en kan deze ronde niet praten of stemmen.");
                target.sendMessage(ChatColor.RED + "Je bent gesaboteerd! Je mag deze ronde niet praten en niet stemmen.");
                return true;
            }
            case "koppel" -> {
                if (!hasRole(p, Role.CUPIDO)) return true;
                if (args.length < 3) {
                    p.sendMessage(ChatColor.AQUA + "Gebruik: /ww koppel <speler1> <speler2>");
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
                p1.sendMessage(ChatColor.AQUA + "Cupido heeft jou gekoppeld aan " + p2.getName() + ".");
                p2.sendMessage(ChatColor.AQUA + "Cupido heeft jou gekoppeld aan " + p1.getName() + ".");
                p.sendMessage(ChatColor.AQUA + "Je hebt " + p1.getName() + " en " + p2.getName() + " gekoppeld.");
                return true;
            }
            default -> {
                p.sendMessage(ChatColor.RED + "Onbekend commando. Typ /ww voor alle commando's.");
                return true;
            }
        }
    }

    private boolean checkCanVote(Player p) {
        if (!gameActive) {
            p.sendMessage(ChatColor.RED + "Er is nu geen actief potje Wolvennacht in MineStad.");
            return false;
        }
        if (currentStage != Stage.DAG_STEMMEN) {
            p.sendMessage(ChatColor.RED + "Stemmen met /ww stem kan alleen tijdens de Dag-fase.");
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
            sender.sendMessage(ChatColor.AQUA + "Geef een spelersnaam op.");
            return null;
        }
        Player target = Bukkit.getPlayer(args[1]);
        if (target == null) {
            sender.sendMessage(ChatColor.RED + "Speler niet gevonden.");
        }
        return target;
    }

    private List<Role> buildRolePool(int playerCount) {
        int wolfCount = (playerCount <= 6) ? 1 : 2;
        int neutralCount;
        if (playerCount <= 6) {
            // 1-6 spelers: maximaal 1 neutrale rol (0 of 1)
            neutralCount = random.nextInt(2);
        } else {
            // 7-10 spelers: 1-2 neutrale rollen
            neutralCount = 1 + random.nextInt(2);
        }

        List<Role> wolvesAvailable = new ArrayList<>(List.of(Role.WEERWOLF, Role.PRAATWOLF, Role.OPPERWOLF));
        List<Role> neutralsAvailable = new ArrayList<>(List.of(Role.CREEPER, Role.KILLER, Role.SABOTEUR, Role.CUPIDO));
        List<Role> goodsAvailable = new ArrayList<>(List.of(
                Role.DORPELING, Role.DOKTER, Role.BURGEMEESTER, Role.RAAF, Role.OMA, Role.NAR, Role.BUILDER
        ));

        Collections.shuffle(wolvesAvailable, random);
        Collections.shuffle(neutralsAvailable, random);
        Collections.shuffle(goodsAvailable, random);

        List<Role> pool = new ArrayList<>();

        for (int i = 0; i < wolfCount; i++) {
            pool.add(wolvesAvailable.get(i % wolvesAvailable.size()));
        }

        for (int i = 0; i < neutralCount && pool.size() < playerCount; i++) {
            pool.add(neutralsAvailable.get(i % neutralsAvailable.size()));
        }

        while (pool.size() < playerCount) {
            pool.add(goodsAvailable.get(pool.size() % goodsAvailable.size()));
        }

        Collections.shuffle(pool, random);
        return pool;
    }

    private void startGame(Player starter) {
        List<Player> online = new ArrayList<>(Bukkit.getOnlinePlayers());
        if (online.isEmpty()) {
            starter.sendMessage(ChatColor.RED + "Geen spelers online om te starten.");
            return;
        }

        stopCycleTask();
        gameActive = true;
        timerPaused = false;
        dayCounter = 1;
        accusedPlayerId = null;
        accusedDisplayName = null;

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
        verdictVotes.clear();

        Collections.shuffle(online, random);
        List<Role> assignedRoles = buildRolePool(online.size());

        String[] secretWords = {"stadhuis", "ticket", "schaduw", "nachtdienst", "spiegel", "fluister"};

        for (int i = 0; i < online.size(); i++) {
            Player p = online.get(i);
            Role role = assignedRoles.get(i);
            playerRoles.put(p.getUniqueId(), role);
            alivePlayers.add(p.getUniqueId());
            p.setGameMode(GameMode.SURVIVAL);

            p.sendMessage(ChatColor.AQUA + "=== WOLVENNACHT IN MINESTAD ===");
            p.sendMessage(ChatColor.AQUA + "Jouw rol: " + role.getTeam().getColor() + role.getName()
                    + ChatColor.GRAY + " (" + role.getTeam().getLabel() + ")");
            p.sendMessage(ChatColor.GRAY + role.getDescription());

            if (role == Role.PRAATWOLF) {
                String word = secretWords[i % secretWords.length];
                praatwolfWords.put(p.getUniqueId(), word);
                p.sendMessage(ChatColor.AQUA + "Jouw geheime woord deze ronde: " + ChatColor.WHITE + ChatColor.BOLD + word);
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
                            p.sendMessage(ChatColor.AQUA + "Jouw doelwit als Killer is: " + ChatColor.WHITE + target.getName());
                        });
            }
        }

        Bukkit.broadcastMessage(ChatColor.AQUA + "Wolvennacht in MineStad is gestart! Typ /ww voor alle commando's of /ww menu voor het menu.");
        switchToNight();
    }

    private void switchToNight() {
        currentStage = Stage.NACHT;
        // 3 minuten = 180 seconden
        secondsLeft = 180;
        sabotagedPlayers.clear();
        votes.clear();
        skippedVotes.clear();
        verdictVotes.clear();
        accusedPlayerId = null;
        accusedDisplayName = null;

        for (UUID id : alivePlayers) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) {
                p.getWorld().setTime(14000L);
            }
        }

        Bukkit.broadcastMessage(ChatColor.AQUA + "=== NACHT " + dayCounter + " (3 min) ===");
        Bukkit.broadcastMessage(ChatColor.AQUA + "De nacht valt over MineStad. Nachtrollen kunnen nu hun acties uitvoeren.");
        startTimer();
    }

    private void switchToDayVoting() {
        currentStage = Stage.DAG_STEMMEN;
        // 7 minuten = 420 seconden
        secondsLeft = 420;
        votes.clear();
        skippedVotes.clear();
        verdictVotes.clear();
        accusedPlayerId = null;
        accusedDisplayName = null;

        for (UUID id : alivePlayers) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) {
                p.getWorld().setTime(1000L);
            }
        }

        Bukkit.broadcastMessage(ChatColor.AQUA + "=== DAG " + dayCounter + " (7 min) ===");
        Bukkit.broadcastMessage(ChatColor.AQUA + "Overleg en stem met /ww stem <naam> of /ww skip.");
        startTimer();
    }

    private void checkAllVotesInEarly() {
        if (!gameActive || currentStage != Stage.DAG_STEMMEN) return;
        long eligibleCount = alivePlayers.stream()
                .filter(id -> !sabotagedPlayers.contains(id))
                .count();
        long castCount = votes.size() + skippedVotes.size();
        if (eligibleCount > 0 && castCount >= eligibleCount) {
            startBallotWait();
        }
    }

    private void startBallotWait() {
        if (!gameActive) return;
        currentStage = Stage.STEMBUS_WACHT;
        secondsLeft = 30;
        Bukkit.broadcastMessage(ChatColor.AQUA + "Wachten totdat alle stemmen in de stembussen zijn gegooid");
        startTimer();
    }

    private void finishBallotWaitAndEnterCourt() {
        if (!gameActive) return;

        Map<UUID, Integer> tally = new HashMap<>();
        for (Map.Entry<UUID, UUID> entry : votes.entrySet()) {
            UUID voterId = entry.getKey();
            UUID targetId = entry.getValue();
            int weight = (playerRoles.get(voterId) == Role.BURGEMEESTER) ? 2 : 1;
            tally.put(targetId, tally.getOrDefault(targetId, 0) + weight);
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
            int count = entry.getValue();
            if (count > highestVotes) {
                highestVotes = count;
                topCandidates.clear();
                topCandidates.add(entry.getKey());
            } else if (count == highestVotes && count > 0) {
                topCandidates.add(entry.getKey());
            }
        }

        if (topCandidates.isEmpty() || highestVotes == 0) {
            Bukkit.broadcastMessage(ChatColor.AQUA + "Geen speler heeft stemmen gekregen. We gaan door naar de volgende nacht.");
            dayCounter++;
            switchToNight();
            return;
        }

        UUID chosenId = topCandidates.get(0);
        if (topCandidates.size() > 1) {
            UUID mayorChoice = breakTieWithBurgemeester(topCandidates);
            chosenId = (mayorChoice != null) ? mayorChoice : topCandidates.get(random.nextInt(topCandidates.size()));
        }

        Player accusedPlayer = Bukkit.getPlayer(chosenId);
        accusedPlayerId = chosenId;
        accusedDisplayName = (accusedPlayer != null) ? accusedPlayer.getName() : "Speler";

        String leaderMessage = ChatColor.AQUA + "Meeste stemmen: " + ChatColor.WHITE + accusedDisplayName
                + ChatColor.AQUA + " (" + highestVotes + " stemmen)";
        Bukkit.broadcastMessage(leaderMessage);
        Bukkit.broadcastMessage(ChatColor.AQUA + "ga naar de rechtbank toe");

        for (Player p : Bukkit.getOnlinePlayers()) {
            p.sendTitle(
                    ChatColor.AQUA + accusedDisplayName,
                    ChatColor.WHITE + "Meeste stemmen (" + highestVotes + ") - ga naar de rechtbank toe",
                    10,
                    70,
                    20
            );
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 1.0f, 1.2f);
        }

        startCourtSpeech();
    }

    private void startCourtSpeech() {
        currentStage = Stage.RECHTBANK_SPEECH;
        // 3 minuten speech = 180 seconden
        secondsLeft = 180;
        Bukkit.broadcastMessage(ChatColor.AQUA + "Rechtbank gestart: " + ChatColor.WHITE + accusedDisplayName
                + ChatColor.AQUA + " heeft 3 minuten voor een speech.");
        startTimer();
    }

    private void startVerdictVoting() {
        if (!gameActive || accusedPlayerId == null) {
            dayCounter++;
            switchToNight();
            return;
        }

        currentStage = Stage.VERDICT_STEMMING;
        secondsLeft = 30;
        verdictVotes.clear();

        Bukkit.broadcastMessage(ChatColor.AQUA + "De speech van " + ChatColor.WHITE + accusedDisplayName
                + ChatColor.AQUA + " is voorbij! Stem nu op Schuldig of Onschuldig in het menu.");

        for (UUID id : alivePlayers) {
            Player p = Bukkit.getPlayer(id);
            if (p != null && !sabotagedPlayers.contains(id)) {
                p.sendMessage(ChatColor.AQUA + "Het stemmenu voor " + ChatColor.WHITE + accusedDisplayName + ChatColor.AQUA + " is geopend.");
                openVerdictGUI(p);
            }
        }
        startTimer();
    }

    private void finishVerdictVoting() {
        if (!gameActive || accusedPlayerId == null) {
            dayCounter++;
            switchToNight();
            return;
        }

        int guiltyCount = 0;
        int innocentCount = 0;

        for (Boolean isGuilty : verdictVotes.values()) {
            if (Boolean.TRUE.equals(isGuilty)) {
                guiltyCount++;
            } else {
                innocentCount++;
            }
        }

        Bukkit.broadcastMessage(ChatColor.AQUA + "Uitslag voor " + ChatColor.WHITE + accusedDisplayName
                + ChatColor.AQUA + ": Schuldig (" + guiltyCount + ") vs. Onschuldig (" + innocentCount + ").");

        if (guiltyCount > innocentCount) {
            Bukkit.broadcastMessage(ChatColor.AQUA + "De meerderheid heeft " + ChatColor.WHITE + accusedDisplayName
                    + ChatColor.AQUA + " SCHULDIG bevonden.");
            eliminatePlayer(accusedPlayerId, "Schuldig bevonden in de rechtbank", true);
        } else {
            Bukkit.broadcastMessage(ChatColor.AQUA + accusedDisplayName + " is vrijgesproken en blijft leven.");
        }

        if (gameActive) {
            dayCounter++;
            switchToNight();
        }
    }

    private void startTimer() {
        stopCycleTask();
        cycleTask = Bukkit.getScheduler().runTaskTimer(this, () -> {
            if (!gameActive) {
                stopCycleTask();
                return;
            }
            if (timerPaused) {
                return;
            }
            if (secondsLeft == 30 || secondsLeft == 10 || secondsLeft == 5) {
                Bukkit.broadcastMessage(ChatColor.AQUA + "Nog " + secondsLeft + " seconden (" + currentStage.getLabel() + ").");
            }
            secondsLeft--;
            if (secondsLeft <= 0) {
                stopCycleTask();
                switch (currentStage) {
                    case NACHT -> switchToDayVoting();
                    case DAG_STEMMEN -> startBallotWait();
                    case STEMBUS_WACHT -> finishBallotWaitAndEnterCourt();
                    case RECHTBANK_SPEECH -> startVerdictVoting();
                    case VERDICT_STEMMING -> finishVerdictVoting();
                    default -> { }
                }
            }
        }, 20L, 20L);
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
            meta.setTitle("Stembriefje");
            meta.setAuthor("Wolvennacht in MineStad");
            meta.addPage(ChatColor.DARK_AQUA + "Wolvennacht in MineStad\n\n"
                    + ChatColor.BLACK + "Jouw stem:\n" + choiceText);
            book.setItemMeta(meta);
        }
        p.getInventory().addItem(book);
    }

    private void revivePlayer(Player target) {
        alivePlayers.add(target.getUniqueId());
        target.setGameMode(GameMode.SURVIVAL);
        Bukkit.broadcastMessage(ChatColor.AQUA + target.getName() + " is weer tot leven gewekt!");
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
        Bukkit.broadcastMessage(ChatColor.AQUA + name + " is uitgeschakeld (" + reason + ").");

        Role role = playerRoles.get(targetId);
        if (votedOut && role == Role.NAR) {
            endGame(ChatColor.AQUA + "De Nar (" + name + ") is weggestemd en wint het spel!");
            return;
        }

        if (votedOut) {
            for (Map.Entry<UUID, UUID> entry : killerTargets.entrySet()) {
                if (entry.getValue().equals(targetId) && alivePlayers.contains(entry.getKey())) {
                    Player killer = Bukkit.getPlayer(entry.getKey());
                    String killerName = killer != null ? killer.getName() : "De Killer";
                    endGame(ChatColor.AQUA + killerName + " (Killer) heeft zijn doelwit " + name + " laten wegstemmen en wint!");
                    return;
                }
            }
        }

        if (role == Role.CREEPER) {
            Bukkit.broadcastMessage(ChatColor.AQUA + "BOEM! De Creeper (" + name + ") ontploft en neemt een speler mee!");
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
            if (r != null && r.getTeam() == TeamType.SLECHT) {
                wolves++;
            } else {
                others++;
            }
        }

        if (wolves == 0) {
            endGame(ChatColor.AQUA + "Alle weerwolven zijn uitgeschakeld! Team Goed wint!");
        } else if (wolves >= others) {
            endGame(ChatColor.AQUA + "De Weerwolven zijn in de meerderheid of gelijk! Team Slecht wint!");
        }
    }

    private void endGame(String message) {
        gameActive = false;
        timerPaused = false;
        currentStage = Stage.GEEN;
        stopCycleTask();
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

    private void fillLightBlueBackground(Inventory gui, int size) {
        ItemStack lightBlue = createStyledItem(Material.LIGHT_BLUE_STAINED_GLASS_PANE, 0, ChatColor.AQUA + " ");
        ItemStack blueBorder = createStyledItem(Material.BLUE_STAINED_GLASS_PANE, 0, ChatColor.BLUE + " ");

        for (int i = 0; i < size; i++) {
            gui.setItem(i, lightBlue);
        }
        for (int col = 0; col < 9; col++) {
            gui.setItem(col, blueBorder);
            if (size >= 18) {
                gui.setItem(size - 9 + col, blueBorder);
            }
        }
    }

    private void openMainGUI(Player p) {
        Inventory gui = Bukkit.createInventory(null, 27, ChatColor.DARK_AQUA + "Wolvennacht - Menu");
        fillLightBlueBackground(gui, 27);

        gui.setItem(10, createStyledItem(Material.CLOCK, 1001,
                ChatColor.AQUA + "" + ChatColor.BOLD + "Spelverloop",
                ChatColor.GRAY + "Nacht (3m), Dag (7m), Stembus (30s),",
                ChatColor.GRAY + "Rechtbank (3m) en Schuldig/Onschuldig.",
                ChatColor.AQUA + "Klik om te openen"));

        gui.setItem(12, createStyledItem(Material.WRITTEN_BOOK, 1002,
                ChatColor.AQUA + "" + ChatColor.BOLD + "Stemmen",
                ChatColor.GRAY + "Stem met /ww stem <naam> voor een boekje",
                ChatColor.GRAY + "of sla over met /ww skip.",
                ChatColor.AQUA + "Klik om te openen"));

        gui.setItem(14, createStyledItem(Material.EMERALD, 1003,
                ChatColor.AQUA + "" + ChatColor.BOLD + "Rollen",
                ChatColor.GREEN + "Emerald = Goed" + ChatColor.GRAY + " | "
                        + ChatColor.RED + "Redstone = Slecht" + ChatColor.GRAY + " | "
                        + ChatColor.GOLD + "Copper = Neutraal",
                ChatColor.AQUA + "Klik om te openen"));

        if (p.isOp() || p.hasPermission("weerwolven.admin")) {
            gui.setItem(16, createStyledItem(Material.COMMAND_BLOCK, 1011,
                    ChatColor.AQUA + "" + ChatColor.BOLD + "Admin Panel",
                    ChatColor.GRAY + "Beheer fases, timers en het potje.",
                    ChatColor.AQUA + "Klik om te openen"));
        }

        gui.setItem(22, createStyledItem(Material.BARRIER, 1004,
                ChatColor.RED + "Sluiten",
                ChatColor.GRAY + "Sluit dit menu"));

        p.openInventory(gui);
    }

    private void openRolesGUI(Player p) {
        Inventory gui = Bukkit.createInventory(null, 36, ChatColor.DARK_AQUA + "Wolvennacht - Rollen");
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

        gui.setItem(31, createStyledItem(Material.ARROW, 1005,
                ChatColor.AQUA + "Terug naar Menu",
                ChatColor.GRAY + "Ga terug naar het hoofdmenu"));

        p.openInventory(gui);
    }

    private void openVotingGuideGUI(Player p) {
        Inventory gui = Bukkit.createInventory(null, 27, ChatColor.DARK_AQUA + "Wolvennacht - Stemmen");
        fillLightBlueBackground(gui, 27);

        gui.setItem(11, createStyledItem(Material.WRITTEN_BOOK, 1006,
                ChatColor.AQUA + "Stemmen met /ww stem <naam>",
                ChatColor.GRAY + "Breng overdag je stem uit op een speler.",
                ChatColor.GRAY + "Je ontvangt direct een stemboekje."));

        gui.setItem(15, createStyledItem(Material.LIGHT_BLUE_DYE, 1007,
                ChatColor.AQUA + "Rechtbank & Schuldig/Onschuldig",
                ChatColor.GRAY + "Na 30s stembus volgt 3m speech en daarna",
                ChatColor.GRAY + "een menu voor Schuldig of Onschuldig."));

        gui.setItem(22, createStyledItem(Material.ARROW, 1005,
                ChatColor.AQUA + "Terug naar Menu",
                ChatColor.GRAY + "Ga terug naar het hoofdmenu"));

        p.openInventory(gui);
    }

    private void openGameFlowGUI(Player p) {
        Inventory gui = Bukkit.createInventory(null, 27, ChatColor.DARK_AQUA + "Wolvennacht - Spelverloop");
        fillLightBlueBackground(gui, 27);

        gui.setItem(10, createStyledItem(Material.CLOCK, 1008,
                ChatColor.AQUA + "1. Nacht (3m) & Dag (7m)",
                ChatColor.GRAY + "3 minuten nacht voor acties, daarna",
                ChatColor.GRAY + "7 minuten overleg en stemmen."));

        gui.setItem(13, createStyledItem(Material.HOPPER, 1009,
                ChatColor.AQUA + "2. Stembus (30s) & Rechtbank (3m)",
                ChatColor.GRAY + "30s wachten, daarna wie de meeste stemmen",
                ChatColor.GRAY + "heeft + 'ga naar de rechtbank toe' + 3m speech."));

        gui.setItem(16, createStyledItem(Material.SHIELD, 1010,
                ChatColor.AQUA + "3. Schuldig of Onschuldig",
                ChatColor.GRAY + "Na 3m speech opent het stemmenu.",
                ChatColor.GRAY + "Meerderheid schuldig = speler gaat dood."));

        gui.setItem(22, createStyledItem(Material.ARROW, 1005,
                ChatColor.AQUA + "Terug naar Menu",
                ChatColor.GRAY + "Ga terug naar het hoofdmenu"));

        p.openInventory(gui);
    }

    private void openAdminGUI(Player p) {
        Inventory gui = Bukkit.createInventory(null, 27, ChatColor.DARK_AQUA + "Wolvennacht - Admin Panel");
        fillLightBlueBackground(gui, 27);

        String statusText = gameActive
                ? ChatColor.AQUA + "Actief (" + currentStage.getLabel() + " - " + secondsLeft + "s)"
                : ChatColor.GRAY + "Inactief";

        gui.setItem(4, createStyledItem(Material.BEACON, 1020,
                ChatColor.AQUA + "Status: Wolvennacht in MineStad",
                statusText,
                ChatColor.GRAY + "Dag: " + dayCounter + " | Levend: " + alivePlayers.size()));

        gui.setItem(10, createStyledItem(Material.BLUE_CANDLE, 1021,
                ChatColor.AQUA + "Start Nacht (3m)",
                ChatColor.GRAY + "Zet het potje direct op Nacht"));

        gui.setItem(11, createStyledItem(Material.SUNFLOWER, 1022,
                ChatColor.AQUA + "Start Dag & Stemmen (7m)",
                ChatColor.GRAY + "Zet het potje direct op Dag"));

        gui.setItem(12, createStyledItem(Material.BELL, 1023,
                ChatColor.AQUA + "Start Stembus (30s) -> Rechtbank",
                ChatColor.GRAY + "Rond stemmen af en ga naar rechtbank"));

        gui.setItem(14, createStyledItem(Material.ANVIL, 1024,
                ChatColor.AQUA + "Open Schuldig / Onschuldig Nu",
                ChatColor.GRAY + "Start direct de verdict-stemming"));

        gui.setItem(15, createStyledItem(Material.REPEATER, 1025,
                ChatColor.AQUA + (timerPaused ? "Hervat Timer" : "Pauzeer Timer"),
                ChatColor.GRAY + "Pauzeer of hervat de actieve timer"));

        gui.setItem(16, createStyledItem(Material.REDSTONE_BLOCK, 1026,
                ChatColor.RED + "Stop Potje",
                ChatColor.GRAY + "Beëindig het huidige potje direct"));

        gui.setItem(22, createStyledItem(Material.ARROW, 1005,
                ChatColor.AQUA + "Terug naar Menu",
                ChatColor.GRAY + "Ga terug naar het hoofdmenu"));

        p.openInventory(gui);
    }

    private void openVerdictGUI(Player p) {
        String targetLabel = (accusedDisplayName != null) ? accusedDisplayName : "Verdachte";
        Inventory gui = Bukkit.createInventory(null, 27, ChatColor.DARK_AQUA + "Wolvennacht - Verdict: " + targetLabel);
        fillLightBlueBackground(gui, 27);

        gui.setItem(11, createStyledItem(Material.REDSTONE_BLOCK, 1030,
                ChatColor.RED + "" + ChatColor.BOLD + "SCHULDIG",
                ChatColor.GRAY + "Verdachte: " + ChatColor.WHITE + targetLabel,
                ChatColor.GRAY + "Stem schuldig (bij meerderheid uitgeschakeld)"));

        gui.setItem(15, createStyledItem(Material.EMERALD_BLOCK, 1031,
                ChatColor.GREEN + "" + ChatColor.BOLD + "ONSCHULDIG",
                ChatColor.GRAY + "Verdachte: " + ChatColor.WHITE + targetLabel,
                ChatColor.GRAY + "Stem onschuldig (blijft leven)"));

        p.openInventory(gui);
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        String title = ChatColor.stripColor(event.getView().getTitle());
        if (!title.startsWith("Wolvennacht - ")) return;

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

        if (title.equals("Wolvennacht - Menu")) {
            switch (plainName) {
                case "Spelverloop" -> openGameFlowGUI(p);
                case "Stemmen" -> openVotingGuideGUI(p);
                case "Rollen" -> openRolesGUI(p);
                case "Admin Panel" -> {
                    if (p.isOp() || p.hasPermission("weerwolven.admin")) {
                        openAdminGUI(p);
                    }
                }
            }
            return;
        }

        if (title.equals("Wolvennacht - Admin Panel")) {
            if (!p.isOp() && !p.hasPermission("weerwolven.admin")) return;
            switch (plainName) {
                case "Start Nacht (3m)" -> {
                    if (!gameActive) startGame(p);
                    switchToNight();
                    openAdminGUI(p);
                }
                case "Start Dag & Stemmen (7m)" -> {
                    if (!gameActive) startGame(p);
                    switchToDayVoting();
                    openAdminGUI(p);
                }
                case "Start Stembus (30s) -> Rechtbank" -> {
                    if (gameActive) {
                        stopCycleTask();
                        startBallotWait();
                    }
                    openAdminGUI(p);
                }
                case "Open Schuldig / Onschuldig Nu" -> {
                    if (gameActive) {
                        if (accusedPlayerId == null && !alivePlayers.isEmpty()) {
                            accusedPlayerId = alivePlayers.iterator().next();
                            Player fallback = Bukkit.getPlayer(accusedPlayerId);
                            accusedDisplayName = fallback != null ? fallback.getName() : "Speler";
                        }
                        stopCycleTask();
                        startVerdictVoting();
                    }
                    openAdminGUI(p);
                }
                case "Pauzeer Timer", "Hervat Timer" -> {
                    timerPaused = !timerPaused;
                    Bukkit.broadcastMessage(ChatColor.AQUA + (timerPaused ? "De spel-timer is gepauzeerd." : "De spel-timer is hervat."));
                    openAdminGUI(p);
                }
                case "Stop Potje" -> {
                    p.closeInventory();
                    endGame(ChatColor.AQUA + "Het potje is gestopt via het Admin Panel.");
                }
            }
            return;
        }

        if (title.startsWith("Wolvennacht - Verdict:")) {
            if (!gameActive || currentStage != Stage.VERDICT_STEMMING) {
                p.closeInventory();
                return;
            }
            if (!alivePlayers.contains(p.getUniqueId())) {
                p.sendMessage(ChatColor.RED + "Uitgeschakelde spelers kunnen niet stemmen.");
                return;
            }
            if (plainName.equals("SCHULDIG")) {
                verdictVotes.put(p.getUniqueId(), true);
                p.sendMessage(ChatColor.AQUA + "Je hebt gestemd op " + ChatColor.RED + "SCHULDIG" + ChatColor.AQUA + ".");
                p.closeInventory();
            } else if (plainName.equals("ONSCHULDIG")) {
                verdictVotes.put(p.getUniqueId(), false);
                p.sendMessage(ChatColor.AQUA + "Je hebt gestemd op " + ChatColor.GREEN + "ONSCHULDIG" + ChatColor.AQUA + ".");
                p.closeInventory();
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
