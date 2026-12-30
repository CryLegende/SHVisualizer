package org.Cry_Legende.sHVisualizer;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.github.retrooper.packetevents.protocol.component.ComponentTypes;
import com.github.retrooper.packetevents.protocol.item.ItemStack;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.protocol.particle.type.ParticleType;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.player.Equipment;
import com.github.retrooper.packetevents.protocol.player.EquipmentSlot;
import com.github.retrooper.packetevents.protocol.world.blockentity.BlockEntityType;
import com.github.retrooper.packetevents.protocol.world.blockentity.BlockEntityTypes;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityEquipment;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerParticle;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerUnloadChunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.WeatherType;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.TileState;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ce que le plugin retire lui-même chez un joueur qui a réduit ses effets visuels, dans ce que le serveur lui envoie : particules,
 * armures et reflets des autres, contenu des blocs éloignés, distance de vue, pluie. Rien ne change dans le monde ni chez les autres.
 * <p>
 * Un paquet n'est ouvert que pour ces joueurs ; pour tous les autres, le type du paquet et une recherche dans une table suffisent. Un paquet
 * que l'on n'arrive pas à lire part tel quel. Chargé seulement si packetevents est là.
 */
final class Allegement extends PacketListenerAbstract implements Listener {

    /** Distance de vue le temps d'un changement : le serveur renvoie ensuite les chunks plus lointains, allégés ou entiers. */
    private static final int REPLI = 2;
    private static final int TICKS_DU_REPLI = 10;
    /** Ticks entre deux regards sur ce qui est devenu proche ou lointain, et blocs de marge avant de retirer ce qui est montré. */
    private static final int SUIVI = 5;
    private static final double MARGE = 4;

    /** Un joueur qui a réduit ses effets. */
    private static final class Etat {
        final Player joueur;
        double px, py, pz;
        /** Des chunks sont arrivés depuis le dernier regard. */
        volatile boolean neuf = true;
        /** Chunks de son jeu qui ont des contenus allégeables. Une fois ajouté (fil réseau), un chunk n'est changé que sur le fil principal. */
        final Map<Long, Chunk> chunks = new ConcurrentHashMap<>();
        volatile boolean sansArmures;
        // particules : un seau d'une seconde
        double jetons = Double.NaN;
        long remplissage;

        Etat(Player joueur) {
            this.joueur = joueur;
        }
    }

    /** Ce que son jeu a d'un bloc à contenu. */
    private static final byte SANS_CONTENU = 0, AIR = 1, ENTIER = 2;

    private static final class Chunk {
        final PaquetChunk.Lu lu;
        final byte[] chezLui;
        /** Contenus entiers chez lui en ce moment. */
        int entiers;

        Chunk(PaquetChunk.Lu lu, byte chezLui) {
            this.lu = lu;
            this.chezLui = new byte[lu.contenus().size()];
            java.util.Arrays.fill(this.chezLui, chezLui);
            this.entiers = chezLui == ENTIER ? this.chezLui.length : 0;
        }
    }

    private final SHVisualizer plugin;
    private final Moteur moteur;
    private final Map<UUID, Etat> etats = new ConcurrentHashMap<>();
    /** Numéros d'entité des joueurs connectés : seule leur armure est cachée, pas celle d'un personnage. */
    private final Map<Integer, UUID> corps = new ConcurrentHashMap<>();
    private final ClientVersion version;
    /** Sort de chaque type de bloc à contenu, par son numéro dans les paquets. */
    private volatile PaquetChunk.Sort[] sorts = new PaquetChunk.Sort[0];
    private volatile Reglages.Allegement reglages;

    Allegement(SHVisualizer plugin, Moteur moteur) {
        super(PacketListenerPriority.HIGHEST);
        this.plugin = plugin;
        this.moteur = moteur;
        ServerVersion serveur = PacketEvents.getAPI().getServerManager().getVersion();
        this.version = serveur.toClientVersion();
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            corps.put(p.getEntityId(), p.getUniqueId());
        }
        recharger();
    }

    void demarrer() {
        PacketEvents.getAPI().getEventManager().registerListener(this);
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        moteur.chaqueTick("allégement", this::suivre);
    }

    void arreter() {
        PacketEvents.getAPI().getEventManager().unregisterListener(this);
        for (Etat e : new ArrayList<>(etats.values())) {
            if (etats.remove(e.joueur.getUniqueId()) != null && e.joueur.isOnline()) {
                e.joueur.setSendViewDistance(-1);
                e.joueur.resetPlayerWeather();
                tout(e);
                equipements(e.joueur);
            }
        }
    }

    /** Nouveaux réglages : les types de blocs sont cherchés une fois, par leur nom. */
    void recharger() {
        Reglages.Allegement r = plugin.reglages().allegement();
        List<PaquetChunk.Sort> liste = new ArrayList<>();
        BlockEntityType t;
        for (int id = 0; id < 512 && (t = BlockEntityTypes.getById(version, id)) != null; id++) {
            String nom = t.getName().getKey();
            liste.add(sort(r, nom));
        }
        sorts = liste.toArray(new PaquetChunk.Sort[0]);
        boolean distance = reglages != null && (reglages.distanceDeVue() != r.distanceDeVue() || reglages.pluie() != r.pluie());
        reglages = r;
        for (Etat e : etats.values()) {
            e.sansArmures = r.mondesSansArmures().contains(e.joueur.getWorld().getName());
            if (distance) {
                monde(e.joueur, r);
            }
        }
    }

    private static PaquetChunk.Sort sort(Reglages.Allegement r, String type) {
        return r.disparaissent().contains(type) ? PaquetChunk.Sort.DISPARAIT : r.seVident().contains(type) ? PaquetChunk.Sort.SE_VIDE : null;
    }

    /** Le type de contenu d'un bloc, d'après son nom : le jeu en donne un seul à toute une famille (tous les panneaux, toutes les têtes). */
    static String type(String bloc) {
        for (String famille : List.of("hanging_sign", "sign", "banner", "_shelf", "campfire", "copper_golem_statue")) {
            if (bloc.endsWith(famille)) {
                return famille.startsWith("_") ? famille.substring(1) : famille;
            }
        }
        return bloc.endsWith("_head") || bloc.endsWith("_skull") ? "skull" : bloc.equals("spawner") ? "mob_spawner"
                : bloc.startsWith("suspicious_") ? "brushable_block" : bloc;
    }

    /** Ce joueur réduit ses effets, ou les remet. Fil principal. « arrive » : il se connecte, rien n'est encore chez lui. */
    void regler(Player p, boolean reduit, boolean arrive) {
        Reglages.Allegement r = reglages;
        if (reduit == etats.containsKey(p.getUniqueId())) {
            return;
        }
        if (reduit) {
            Etat e = new Etat(p);
            e.sansArmures = r.mondesSansArmures().contains(p.getWorld().getName());
            etats.put(p.getUniqueId(), e);
            if (r.pluie()) {
                p.setPlayerWeather(WeatherType.CLEAR);
            }
        } else {
            Etat e = etats.remove(p.getUniqueId());
            p.resetPlayerWeather();
            tout(e);
        }
        equipements(p);
        // les chunks déjà chez lui repassent par le serveur : ils reviennent allégés, ou entiers
        if (!arrive && r.chunks()) {
            p.setSendViewDistance(REPLI);
            moteur.apres(TICKS_DU_REPLI, () -> {
                if (p.isOnline()) {
                    distance(p);
                    Etat e = etats.get(p.getUniqueId());
                    if (e != null) {
                        voisins(e, r);
                    }
                }
            });
        } else {
            distance(p);
        }
    }

    private void distance(Player p) {
        int d = reglages.distanceDeVue();
        p.setSendViewDistance(d > 0 && etats.containsKey(p.getUniqueId()) ? Math.min(d, Math.max(REPLI, p.getWorld().getSendViewDistance())) : -1);
    }

    private void monde(Player p, Reglages.Allegement r) {
        distance(p);
        if (r.pluie()) {
            p.setPlayerWeather(WeatherType.CLEAR);
        } else {
            p.resetPlayerWeather();
        }
    }

    // ------------------------------------------------------------------ joueurs

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent e) {
        corps.put(e.getPlayer().getEntityId(), e.getPlayer().getUniqueId());
        // avant l'envoi du premier chunk : tout arrive déjà allégé
        if (moteur.reduit(e.getPlayer())) {
            regler(e.getPlayer(), true, true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent e) {
        corps.remove(e.getPlayer().getEntityId());
        etats.remove(e.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onWorld(PlayerChangedWorldEvent e) {
        Etat etat = etats.get(e.getPlayer().getUniqueId());
        if (etat != null) {
            etat.sansArmures = reglages.mondesSansArmures().contains(e.getPlayer().getWorld().getName());
            Player p = e.getPlayer();
            moteur.plusTard(() -> {
                if (p.isOnline() && etats.get(p.getUniqueId()) == etat) {
                    monde(p, reglages);
                }
            });
        }
    }

    /** Redit à ce joueur ce que portent les autres joueurs qu'il voit : le paquet repasse par le tri. */
    private void equipements(Player p) {
        for (Player autre : p.getWorld().getPlayers()) {
            if (autre == p || !autre.getTrackedBy().contains(p)) {
                continue;
            }
            Map<org.bukkit.inventory.EquipmentSlot, org.bukkit.inventory.ItemStack> porte = new EnumMap<>(org.bukkit.inventory.EquipmentSlot.class);
            for (org.bukkit.inventory.EquipmentSlot s : List.of(org.bukkit.inventory.EquipmentSlot.HEAD, org.bukkit.inventory.EquipmentSlot.CHEST,
                    org.bukkit.inventory.EquipmentSlot.LEGS, org.bukkit.inventory.EquipmentSlot.FEET, org.bukkit.inventory.EquipmentSlot.HAND,
                    org.bukkit.inventory.EquipmentSlot.OFF_HAND)) {
                porte.put(s, autre.getInventory().getItem(s));
            }
            p.sendEquipmentChange(autre, porte);
        }
    }

    // ------------------------------------------------------------------ contenu des blocs

    /** Les chunks du repli n'ont pas quitté son jeu : ils y sont encore entiers, le suivi en retirera ce qui est loin. */
    private void voisins(Etat e, Reglages.Allegement r) {
        World w = e.joueur.getWorld();
        Location l = e.joueur.getLocation();
        int x = l.getBlockX() >> 4, z = l.getBlockZ() >> 4, rayon = REPLI + 1;
        for (int cx = x - rayon; cx <= x + rayon; cx++) {
            for (int cz = z - rayon; cz <= z + rayon; cz++) {
                long cle = org.bukkit.Chunk.getChunkKey(cx, cz);
                if (e.chunks.containsKey(cle) || !w.isChunkLoaded(cx, cz) || !e.joueur.isChunkSent(cle)) {
                    continue;
                }
                List<PaquetChunk.Contenu> contenus = new ArrayList<>();
                for (BlockState b : w.getChunkAt(cx, cz).getTileEntities(false)) {
                    PaquetChunk.Sort sort = sort(r, type(b.getType().getKey().getKey()));
                    if (sort != null) {
                        contenus.add(new PaquetChunk.Contenu((b.getX() & 15) << 4 | b.getZ() & 15, b.getY(), sort));
                    }
                }
                if (!contenus.isEmpty()) {
                    e.chunks.putIfAbsent(cle, new Chunk(new PaquetChunk.Lu(cx, cz, contenus), ENTIER));
                }
            }
        }
        e.neuf = true;
    }

    /** Chaque tick, fil principal : ce dont un joueur s'est approché lui est rendu, ce dont il s'est éloigné lui est retiré. */
    private void suivre() {
        if (etats.isEmpty() || moteur.tick() % SUIVI != 0) {
            return;
        }
        double portee = reglages.porteeContenus();
        for (Etat e : etats.values()) {
            Location l = e.joueur.getLocation();
            double dx = l.getX() - e.px, dy = l.getY() - e.py, dz = l.getZ() - e.pz;
            if (!e.neuf && dx * dx + dy * dy + dz * dz < 1) {
                continue;
            }
            e.neuf = false;
            e.px = l.getX();
            e.py = l.getY();
            e.pz = l.getZ();
            World w = e.joueur.getWorld();
            for (Chunk c : e.chunks.values()) {
                // un chunk trop loin, et déjà allégé, n'a rien à rendre : ses contenus ne sont pas relus
                double mx = Math.abs((c.lu.cx() << 4) + 8 - e.px) - 8, mz = Math.abs((c.lu.cz() << 4) + 8 - e.pz) - 8;
                if (c.entiers == 0 && (mx > portee || mz > portee)) {
                    continue;
                }
                trierContenus(e, w, c, portee);
            }
        }
    }

    private static void trierContenus(Etat e, World w, Chunk c, double portee) {
        int cx = c.lu.cx(), cz = c.lu.cz();
        if (!w.isChunkLoaded(cx, cz) || !e.joueur.isChunkSent(org.bukkit.Chunk.getChunkKey(cx, cz))) {
            // pas encore chez lui : au prochain regard
            e.neuf = true;
            return;
        }
        List<PaquetChunk.Contenu> contenus = c.lu.contenus();
        for (int i = 0; i < c.chezLui.length; i++) {
            PaquetChunk.Contenu x = contenus.get(i);
            double dx = x.x(cx) + 0.5 - e.px, dy = x.y() + 0.5 - e.py - 1.6, dz = x.z(cz) + 0.5 - e.pz, d = dx * dx + dy * dy + dz * dz;
            if (c.chezLui[i] != ENTIER ? d <= portee * portee : d > (portee + MARGE) * (portee + MARGE)) {
                changer(e, w, c, i, c.chezLui[i] != ENTIER);
            }
        }
    }

    /**
     * Rend un bloc entier, ou l'allège. Son jeu ne crée un contenu, ou ne l'oublie, que si le bloc change : de l'air, puis le vrai bloc, puis
     * son contenu, dans la même image.
     */
    private static void changer(Etat e, World w, Chunk c, int i, boolean entier) {
        PaquetChunk.Contenu x = c.lu.contenus().get(i);
        Block b = w.getBlockAt(x.x(c.lu.cx()), x.y(), x.z(c.lu.cz()));
        Location l = b.getLocation();
        if (c.chezLui[i] == ENTIER) {
            c.entiers--;
        }
        if (c.chezLui[i] != AIR) {
            e.joueur.sendBlockChange(l, Material.AIR.createBlockData());
        }
        if (!entier && x.sort() == PaquetChunk.Sort.DISPARAIT) {
            c.chezLui[i] = AIR;
            return;
        }
        e.joueur.sendBlockChange(l, b.getBlockData());
        if (entier && b.getState() instanceof TileState t) {
            e.joueur.sendBlockUpdate(l, t);
        }
        c.chezLui[i] = entier ? ENTIER : SANS_CONTENU;
        c.entiers += entier ? 1 : 0;
    }

    /** Rend à un joueur tout ce qui lui était encore caché. */
    private void tout(Etat e) {
        World w = e.joueur.getWorld();
        for (Chunk c : e.chunks.values()) {
            if (!w.isChunkLoaded(c.lu.cx(), c.lu.cz()) || !e.joueur.isChunkSent(org.bukkit.Chunk.getChunkKey(c.lu.cx(), c.lu.cz()))) {
                continue;
            }
            for (int i = 0; i < c.chezLui.length; i++) {
                if (c.chezLui[i] != ENTIER) {
                    changer(e, w, c, i, true);
                }
            }
        }
    }

    // ------------------------------------------------------------------ paquets

    @Override
    public void onPacketSend(PacketSendEvent event) {
        if (etats.isEmpty() || !(event.getPacketType() instanceof PacketType.Play.Server type)) {
            return;
        }
        switch (type) {
            case PARTICLE, ENTITY_EQUIPMENT, CHUNK_DATA, UNLOAD_CHUNK, RESPAWN, JOIN_GAME -> {
                UUID id = event.getUser() == null ? null : event.getUser().getUUID();
                Etat e = id == null || event.isCancelled() ? null : etats.get(id);
                if (e != null) {
                    try {
                        trier(event, type, e, id);
                    } catch (RuntimeException x) {
                        // illisible : il part tel quel
                        moteur.plusTard(() -> moteur.signaler(x));
                    }
                }
            }
            default -> {
            }
        }
    }

    private void trier(PacketSendEvent event, PacketTypeCommon type, Etat e, UUID id) {
        if (type == PacketType.Play.Server.PARTICLE) {
            particules(event, e);
        } else if (type == PacketType.Play.Server.ENTITY_EQUIPMENT) {
            equipement(event, e, id);
        } else if (type == PacketType.Play.Server.CHUNK_DATA) {
            PaquetChunk.Sort[] s = sorts;
            PaquetChunk.Lu lu = PaquetChunk.alleger(event.getByteBuf(), n -> n < s.length ? s[n] : null);
            long cle = org.bukkit.Chunk.getChunkKey(lu.cx(), lu.cz());
            if (lu.contenus().isEmpty()) {
                e.chunks.remove(cle);
            } else {
                e.chunks.put(cle, new Chunk(lu, SANS_CONTENU));
                e.neuf = true;
            }
        } else if (type == PacketType.Play.Server.UNLOAD_CHUNK) {
            WrapperPlayServerUnloadChunk p = new WrapperPlayServerUnloadChunk(event);
            e.chunks.remove(org.bukkit.Chunk.getChunkKey(p.getChunkX(), p.getChunkZ()));
        } else {
            // autre monde, ou réapparition : son jeu a tout oublié
            e.chunks.clear();
        }
    }

    private void particules(PacketSendEvent event, Etat e) {
        Reglages.Particules r = reglages.particules();
        WrapperPlayServerParticle p = new WrapperPlayServerParticle(event);
        ParticleType<?> genre = p.getParticle().getType();
        if (genre != null && r.toujours().contains(genre.getName().getKey())) {
            return;
        }
        Location l = e.joueur.getLocation();
        double dx = p.getPosition().getX() - l.getX(), dy = p.getPosition().getY() - l.getY(), dz = p.getPosition().getZ() - l.getZ();
        if (dx * dx + dy * dy + dz * dz > r.portee() * r.portee() || !jeton(e, r.parSeconde())) {
            event.setCancelled(true);
        } else if (p.getParticleCount() > r.quantite()) {
            p.setParticleCount(r.quantite());
            event.markForReEncode(true);
        }
    }

    /** Tant d'envois par seconde au plus ; l'ordre d'arrivée décide. */
    private static boolean jeton(Etat e, int parSeconde) {
        long t = System.nanoTime();
        e.jetons = Double.isNaN(e.jetons) ? parSeconde : Math.min(parSeconde, e.jetons + (t - e.remplissage) / 1e9 * parSeconde);
        e.remplissage = t;
        if (e.jetons < 1) {
            return false;
        }
        e.jetons--;
        return true;
    }

    private void equipement(PacketSendEvent event, Etat e, UUID id) {
        Reglages.Allegement r = reglages;
        WrapperPlayServerEntityEquipment p = new WrapperPlayServerEntityEquipment(event);
        UUID porteur = corps.get(p.getEntityId());
        if (id.equals(porteur)) {
            return;
        }
        boolean change = false;
        for (Equipment q : p.getEquipment()) {
            ItemStack objet = q.getItem();
            if (objet == null || objet.isEmpty()) {
                continue;
            }
            boolean main = q.getSlot() == EquipmentSlot.MAIN_HAND || q.getSlot() == EquipmentSlot.OFF_HAND;
            if (e.sansArmures && porteur != null && !main) {
                q.setItem(ItemStack.EMPTY);
                change = true;
            } else if (r.reflets() && objet.isEnchanted(version)) {
                ItemStack mat = objet.copy();
                mat.unsetComponent(ComponentTypes.ENCHANTMENTS);
                mat.unsetComponent(ComponentTypes.STORED_ENCHANTMENTS);
                mat.setComponent(ComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, false);
                q.setItem(mat);
                change = true;
            }
        }
        if (change) {
            event.markForReEncode(true);
        }
    }

    /** Joueurs allégés, contenus de blocs cachés chez eux : pour /shvisualizer info. */
    int[] compte() {
        int caches = 0;
        for (Etat e : etats.values()) {
            for (Chunk c : e.chunks.values()) {
                for (byte b : c.chezLui) {
                    caches += b == ENTIER ? 0 : 1;
                }
            }
        }
        return new int[] {etats.size(), caches};
    }
}
