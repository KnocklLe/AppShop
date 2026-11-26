package fr.monbudgetcourses.domain.products

import fr.monbudgetcourses.core.text.TextNormalizer

/** Clés stables des catégories par défaut (indépendantes des identifiants en base). */
object CategoryKeys {
    const val FRUITS_LEGUMES = "fruits_legumes"
    const val VIANDES_POISSONS = "viandes_poissons"
    const val PRODUITS_LAITIERS = "produits_laitiers"
    const val BOULANGERIE = "boulangerie"
    const val BOISSONS = "boissons"
    const val EPICERIE = "epicerie"
    const val SURGELES = "surgeles"
    const val HYGIENE = "hygiene"
    const val ENTRETIEN = "entretien"
    const val AUTRES = "autres"
}

/**
 * Classement automatique d'un produit dans une catégorie à partir de son libellé
 * (tickets français). Le mot-clé le plus long l'emporte : « crème glacée » → Surgelés
 * plutôt que « crème » → Produits laitiers. Les choix de l'utilisateur sont mémorisés
 * ailleurs (table produits) et priment toujours sur cette heuristique.
 */
object ProductCategorizer {
    private val keywords: Map<String, List<String>> = mapOf(
        CategoryKeys.FRUITS_LEGUMES to listOf(
            "pomme", "pommes", "poire", "poires", "banane", "bananes", "orange", "oranges", "citron", "citrons",
            "clementine", "clementines", "mandarine", "kiwi", "kiwis", "fraise", "fraises", "framboise", "framboises",
            "raisin", "raisins", "peche", "peches", "nectarine", "abricot", "abricots", "cerise", "cerises", "melon",
            "pasteque", "ananas", "mangue", "avocat", "avocats", "tomate", "tomates", "salade", "laitue", "carotte",
            "carottes", "courgette", "courgettes", "aubergine", "poivron", "poivrons", "concombre", "oignon", "oignons",
            "ail", "echalote", "echalotes", "pomme de terre", "pommes de terre", "pdt", "patate", "poireau", "poireaux",
            "chou", "brocoli", "brocolis", "epinard", "epinards", "haricot vert", "haricots verts", "champignon",
            "champignons", "radis", "betterave", "navet", "celeri", "fenouil", "potiron", "courge", "legume", "legumes",
            "fruit", "fruits", "persil", "basilic", "coriandre", "menthe", "endive", "endives", "mache", "roquette",
            "artichaut", "asperge", "asperges", "myrtille", "myrtilles", "pamplemousse", "figue", "prune", "prunes",
            "grenade", "litchi", "noix de coco", "gingembre", "patate douce", "butternut", "ciboulette"
        ),
        CategoryKeys.VIANDES_POISSONS to listOf(
            "poulet", "dinde", "boeuf", "veau", "porc", "agneau", "canard", "steak", "steaks", "hache", "viande",
            "jambon", "saucisse", "saucisses", "saucisson", "lardon", "lardons", "bacon", "chorizo", "merguez",
            "escalope", "escalopes", "roti", "entrecote", "bavette", "poisson", "saumon", "thon", "cabillaud", "colin",
            "merlu", "crevette", "crevettes", "moule", "moules", "sardine", "sardines", "truite", "surimi",
            "cordon bleu", "nuggets", "rillettes", "filet de poulet", "cuisse", "cuisses", "aiguillette", "aiguillettes",
            "boudin", "andouillette", "knack", "knacks", "chipolata", "chipolatas", "volaille", "lapin", "dorade",
            "maquereau", "hareng", "gambas", "calamar", "blanc de poulet", "pave de saumon", "jambon cru"
        ),
        CategoryKeys.PRODUITS_LAITIERS to listOf(
            "lait", "yaourt", "yaourts", "yoghourt", "yogourt", "fromage", "fromages", "emmental", "comte", "camembert",
            "brie", "mozzarella", "raclette", "chevre", "roquefort", "parmesan", "gruyere", "beurre", "creme",
            "creme fraiche", "skyr", "petit suisse", "petits suisses", "fromage blanc", "faisselle", "kefir", "oeuf",
            "oeufs", "reblochon", "feta", "coulommiers", "cancoillotte", "mascarpone", "ricotta", "cheddar",
            "creme dessert", "danette", "activia", "lait demi ecreme", "lait entier", "fromage rape", "rape"
        ),
        CategoryKeys.BOULANGERIE to listOf(
            "pain", "pains", "baguette", "baguettes", "croissant", "croissants", "brioche", "viennoiserie",
            "pain au chocolat", "pains au chocolat", "chocolatine", "tradition", "ficelle", "pain de mie", "tarte",
            "tartelette", "gateau", "eclair", "flan", "chausson", "muffin", "muffins", "donut", "beignet", "beignets",
            "pain complet", "pain aux cereales", "fougasse", "galette", "crepes", "crepe", "madeleine", "madeleines"
        ),
        CategoryKeys.BOISSONS to listOf(
            "eau", "eau minerale", "eau gazeuse", "cristaline", "evian", "vittel", "volvic", "perrier", "badoit",
            "contrex", "hepar", "coca", "cola", "coca cola", "pepsi", "orangina", "schweppes", "ice tea", "fanta",
            "sprite", "oasis", "jus", "jus d orange", "nectar", "soda", "limonade", "sirop", "vin", "vin rouge",
            "vin blanc", "rose", "bordeaux", "champagne", "cremant", "cidre", "biere", "bieres", "heineken",
            "kronenbourg", "leffe", "desperados", "whisky", "vodka", "rhum", "gin", "pastis", "ricard", "aperitif",
            "boisson", "boissons", "smoothie", "red bull", "monster", "redbull", "tropicana", "innocent"
        ),
        CategoryKeys.EPICERIE to listOf(
            "pates", "pate", "spaghetti", "spaghettis", "tagliatelles", "penne", "coquillettes", "riz", "farine",
            "sucre", "sel", "poivre", "huile", "vinaigre", "moutarde", "mayonnaise", "ketchup", "sauce", "conserve",
            "cafe", "the", "infusion", "chocolat", "cereales", "muesli", "biscuit", "biscuits", "confiture", "miel",
            "nutella", "pate a tartiner", "chips", "compote", "compotes", "soupe", "lentilles", "pois chiches",
            "haricots", "mais", "olive", "olives", "epices", "bouillon", "levure", "cacao", "bonbon", "bonbons",
            "semoule", "quinoa", "couscous", "pesto", "puree", "gateaux", "cookies", "madeleines", "petit beurre",
            "capsules", "dosettes", "cafe moulu", "thon en boite", "sardines a l huile", "crackers", "amandes",
            "noisettes", "cacahuetes", "pistaches", "fruits secs", "tomates pelees", "coulis", "concentre", "vinaigrette",
            "barre", "barres", "gaufres", "pain grille", "biscottes", "lasagnes", "ravioli", "raviolis", "nouilles"
        ),
        CategoryKeys.SURGELES to listOf(
            "surgele", "surgeles", "surg", "glace", "glaces", "creme glacee", "sorbet", "frites", "pizza surgelee",
            "legumes surgeles", "poisson pane", "batonnets", "picard", "esquimau", "cornet", "cornets", "magnum",
            "poelee", "galettes de legumes", "steak hache surgele", "nuggets surgeles"
        ),
        CategoryKeys.HYGIENE to listOf(
            "shampoing", "shampooing", "apres shampoing", "gel douche", "douche", "savon", "dentifrice",
            "brosse a dents", "deodorant", "deo", "rasoir", "rasoirs", "mousse a raser", "coton", "cotons",
            "coton tige", "papier toilette", "papier hygienique", "mouchoir", "mouchoirs", "serviette hygienique",
            "serviettes hygieniques", "tampon", "tampons", "couche", "couches", "lingette", "lingettes",
            "creme hydratante", "maquillage", "parfum", "bain de bouche", "protege slip", "gel", "lotion",
            "creme solaire", "vernis", "demaquillant", "pansement", "pansements", "colgate", "signal", "dove",
            "nivea", "pampers", "lotus", "le petit marseillais"
        ),
        CategoryKeys.ENTRETIEN to listOf(
            "lessive", "adoucissant", "liquide vaisselle", "vaisselle", "pastilles lave vaisselle", "lave vaisselle",
            "tablettes lave vaisselle", "eponge", "eponges", "javel", "nettoyant", "detergent", "desinfectant", "sac poubelle",
            "sacs poubelle", "poubelle", "essuie tout", "sopalin", "film alimentaire", "papier aluminium",
            "aluminium", "papier cuisson", "canard wc", "destop", "ajax", "mr propre", "cif", "sanitaire", "vitres",
            "serpillere", "balai", "ampoule", "piles", "pile", "anticalcaire", "detachant", "ariel", "skip", "lessive persil",
            "sun", "finish", "febreze", "desodorisant", "allume feu", "gants menage", "microfibre"
        )
    )

    private val index: List<Pair<String, String>> =
        keywords.flatMap { (cat, words) -> words.map { TextNormalizer.key(it) to cat } }
            .sortedByDescending { it.first.length }

    /** Retourne la clé de catégorie la plus probable, ou null si aucune correspondance. */
    fun categorize(productName: String): String? {
        val key = TextNormalizer.key(productName)
        if (key.isBlank()) return null
        val padded = " $key "
        // "persil" est à la fois un légume et une marque de lessive : le contexte ("lessive", "liquide") tranche.
        return index.firstOrNull { (kw, _) -> padded.contains(" $kw ") }?.second
    }
}
