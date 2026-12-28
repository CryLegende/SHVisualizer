package org.Cry_Legende.sHVisualizer;

import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Display;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** La configuration livrée dans le jar se lit sans erreur ni avertissement, et dit ce qu'on attend d'elle. */
class ReglagesTest {

    /** Hors serveur, pas de registre des particules : on les cherche dans l'énumération. */
    @BeforeAll
    static void particulesSansServeur() {
        Reglages.particules = nom -> {
            String n = nom.strip().toLowerCase(Locale.ROOT);
            n = n.startsWith("minecraft:") ? n.substring("minecraft:".length()) : n;
            for (Particle p : Particle.values()) {
                if (p.name().equalsIgnoreCase(n) || p.getKey().getKey().equals(n)) {
                    return p;
                }
            }
            return null;
        };
    }

    private static YamlConfiguration jar() {
        return YamlConfiguration.loadConfiguration(new InputStreamReader(
                ReglagesTest.class.getResourceAsStream("/config.yml"), StandardCharsets.UTF_8));
    }

    /** Les commandes des autres effets : aucune dans le fichier livré, celles du serveur dans l'ordre écrit. */
    @Test
    void commandesDesAutresEffets() {
        assertTrue(Reglages.lire(jar(), jar(), a -> { }).suites().coupe().isEmpty());
        YamlConfiguration serveur = jar();
        serveur.set("effets.a-la-coupure", List.of("particules off {joueur}", "sons off {joueur}"));
        serveur.set("effets.au-retour", List.of("particules on {joueur}"));
        Reglages.Suites s = Reglages.lire(serveur, jar(), a -> { }).suites();
        assertEquals(List.of("particules off {joueur}", "sons off {joueur}"), s.coupe());
        assertEquals(List.of("particules on {joueur}"), s.remise());
    }

    /** Un effet ajouté à la liste est le seul lancé pour qui avait déjà coupé les siens ; en retirer un ne lance rien. */
    @Test
    void effetAjouteApresCoupure() {
        Reglages.Suites s = new Reglages.Suites(List.of("a off {joueur}", "b off {joueur}", "c off {joueur}"), List.of());
        assertEquals(List.of("c off {joueur}"), s.neufs(List.of("b off {joueur}", "a off {joueur}")));
        assertEquals(s.coupe(), s.neufs(List.of()));
        assertTrue(s.neufs(List.of("a off {joueur}", "b off {joueur}", "c off {joueur}", "retiree off {joueur}")).isEmpty());
    }

    @Test
    void configParDefautValide() {
        List<String> avertissements = new ArrayList<>();
        Reglages r = Reglages.lire(jar(), jar(), avertissements::add);
        assertTrue(avertissements.isEmpty(), avertissements.toString());
        assertEquals(Reglages.Mode.POSE, r.tables().parBloc().get(Material.CRAFTING_TABLE).mode());
        assertEquals(9, r.tables().parBloc().get(Material.CRAFTING_TABLE).cases().size());
        assertEquals(Reglages.Mode.ENCHANTEMENT, r.tables().parBloc().get(Material.ENCHANTING_TABLE).mode());
        assertEquals(Reglages.Presentation.CARTE, r.tables().parBloc().get(Material.CARTOGRAPHY_TABLE).presentation());
        assertTrue(r.tables().parBloc().containsKey(Material.DAMAGED_ANVIL));
        assertTrue(r.conteneurs().parBloc().get(Material.CHEST).dessus());
        assertFalse(r.conteneurs().parBloc().get(Material.BARREL).dessus());
        assertTrue(r.conteneurs().parBloc().containsKey(Material.PURPLE_SHULKER_BOX));
        assertTrue(r.conteneurs().parBloc().containsKey(Material.SHULKER_BOX));
        // textes : debout, sans fond, avec ombre
        assertEquals(Display.Billboard.VERTICAL, r.etiquettes().orientation());
        assertEquals(0, r.etiquettes().fond().getAlpha());
        assertTrue(r.etiquettes().ombre());
    }

    @Test
    void blocsAPlat() {
        Reglages r = Reglages.lire(jar(), jar(), a -> {
        });
        // dessinés comme une image par le jeu
        for (Material m : List.of(Material.OAK_SAPLING, Material.CHERRY_DOOR, Material.OAK_HANGING_SIGN, Material.TORCH,
                Material.RAIL, Material.HOPPER, Material.RED_CANDLE, Material.IRON_BARS, Material.DEAD_BRAIN_CORAL_FAN)) {
            assertTrue(r.objets().aPlat().contains(m), m.name());
        }
        // dessinés en volume : un motif trop large les aurait pris
        for (Material m : List.of(Material.STONE, Material.SEA_LANTERN, Material.JACK_O_LANTERN, Material.MANGROVE_ROOTS,
                Material.BRAIN_CORAL_BLOCK, Material.OAK_TRAPDOOR, Material.CHEST, Material.WHITE_BANNER, Material.TORCHFLOWER_CROP)) {
            assertFalse(r.objets().aPlat().contains(m), m.name());
        }
    }

    @Test
    void valeurFausseNommee() {
        YamlConfiguration fichier = new YamlConfiguration();
        fichier.set("joueurs.periode", "dix");
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> Reglages.lire(fichier, jar(), a -> {
        }));
        assertTrue(e.getMessage().contains("joueurs.periode"), e.getMessage());
    }

    /**
     * Ce qui ferait planter une animation en plein vol est refusé dès la lecture, en nommant la clé ; une particule ou un
     * objet que le jeu ne connaît pas (ou plus) est signalé et remplacé par celui du jar.
     */
    @Test
    void sonEtParticuleVerifies() {
        YamlConfiguration son = new YamlConfiguration();
        son.set("objets.vol.son", "ENTITY_ITEM_PICKUP");
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> Reglages.lire(son, jar(), a -> {
        }));
        assertTrue(e.getMessage().contains("objets.vol.son"), e.getMessage());

        YamlConfiguration particule = new YamlConfiguration();
        particule.set("tables.prise.particule", "DUST");
        List<String> avertissements = new ArrayList<>();
        Reglages r = Reglages.lire(particule, jar(), avertissements::add);
        assertTrue(avertissements.toString().contains("tables.prise.particule"), avertissements.toString());
        assertEquals(Reglages.lire(jar(), jar(), a -> {
        }).tables().prise().particule(), r.tables().prise().particule());

        YamlConfiguration muet = new YamlConfiguration();
        muet.set("objets.vol.son", "");
        assertEquals("", Reglages.lire(muet, jar(), a -> {
        }).objets().vol().son());
        assertFalse(Reglages.lire(new YamlConfiguration(), jar(), a -> {
        }).conteneurs().parBloc().isEmpty());
        assertTrue(Reglages.lire(new YamlConfiguration(), jar(), a -> {
        }).conteneurs().menus());
    }

    @Test
    void cleAbsentePrendLeJar() {
        // un fichier de serveur plus vieux que le jar : ce qui lui manque vient du jar
        Reglages r = Reglages.lire(new YamlConfiguration(), jar(), a -> {
        });
        assertEquals(10, r.joueurs().periode());
        assertTrue(r.spawner().actif());
        assertTrue(r.spawner().raisons().actif());
        assertTrue(r.pupitre().actif());
        assertTrue(r.pupitre().ignorer().isEmpty());
    }

    @Test
    void titreDeLivreIgnore() {
        YamlConfiguration fichier = new YamlConfiguration();
        fichier.set("pupitre.ignorer", List.of("Livre .*"));
        assertEquals(1, Reglages.lire(fichier, jar(), a -> {
        }).pupitre().ignorer().size());
        fichier.set("pupitre.ignorer", List.of("[a-"));
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> Reglages.lire(fichier, jar(), a -> {
        }));
        assertTrue(e.getMessage().contains("pupitre.ignorer"), e.getMessage());
    }

    /** Chaque raison d'un spawner arrêté a son texte, sauf « inconnu », qui n'écrit rien ; et aucun texte ne reste sans raison. */
    @Test
    void uneRaisonUnTexte() {
        YamlConfiguration messages = YamlConfiguration.loadConfiguration(new InputStreamReader(
                ReglagesTest.class.getResourceAsStream("/messages.yml"), StandardCharsets.UTF_8));
        List<String> attendues = new ArrayList<>();
        for (Arret a : Arret.values()) {
            if (a != Arret.INCONNU) {
                attendues.add(a.cle());
                assertFalse(messages.getStringList("spawner.arret." + a.cle()).isEmpty(), a.cle());
            }
        }
        assertEquals(java.util.Set.copyOf(attendues), messages.getConfigurationSection("spawner.arret").getKeys(false));
    }
}
