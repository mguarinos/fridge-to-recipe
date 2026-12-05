package com.mguarinos.fridgetorecipe.domain.ingredients

import com.mguarinos.fridgetorecipe.domain.model.AppLanguage

/**
 * What a broad "avoid" entry such as "nuts" or "dairy" stands for. The lists are short and
 * incomplete: they catch the obvious members and nothing hidden in a product.
 */
object FoodGroups {
    class Group(names: String, members: String, harmless: String = "") {
        val names = phrases(names)
        val members = phrases(members)

        /** Phrases that contain a member's word without being that food. */
        val harmless = phrases(harmless)

        private fun phrases(list: String) = list.split(',').map(Normalizer::words).filter { it.isNotEmpty() }
    }

    private val english = listOf(
        Group(
            names = "nut,tree nut",
            members = "almond,walnut,hazelnut,cashew,pecan,pistachio,macadamia,brazil nut,pine nut,peanut," +
                "chestnut,praline,marzipan",
            harmless = "water chestnut"
        ),
        Group(
            names = "dairy,milk product,lactose",
            members = "milk,butter,buttermilk,cheese,cream,yogurt,yoghurt,ghee,parmesan,mozzarella,cheddar," +
                "feta,ricotta,mascarpone",
            harmless = "peanut butter,almond butter,cocoa butter,coconut milk,almond milk,oat milk,soy milk," +
                "rice milk,coconut cream,cream of tartar"
        ),
        Group(
            names = "gluten",
            members = "wheat,flour,bread,breadcrumb,pasta,spaghetti,noodle,barley,rye,couscous,semolina,bulgur," +
                "spelt,soy sauce",
            harmless = "rice flour,corn flour,chickpea flour,almond flour,rice noodle"
        ),
        Group(
            names = "shellfish,seafood",
            members = "shrimp,prawn,crab,lobster,mussel,clam,oyster,scallop,crayfish,langoustine,squid,octopus"
        ),
        Group(
            names = "fish,seafood",
            members = "salmon,tuna,cod,anchovy,anchovies,sardine,trout,haddock,mackerel,hake,sea bass"
        ),
        Group(
            names = "meat",
            members = "beef,pork,chicken,lamb,turkey,duck,veal,ham,bacon,sausage,chorizo,salami,mince"
        ),
        Group(names = "pork", members = "ham,bacon,sausage,chorizo,salami,lard,prosciutto,pancetta"),
        Group(names = "egg", members = "mayonnaise,mayo,meringue,aioli")
    )

    private val french = listOf(
        Group(
            names = "noix,fruit à coque,fruits à coque",
            members = "amande,noisette,noix de cajou,cajou,pécan,pistache,macadamia,pignon,cacahuète,arachide," +
                "marron,châtaigne,praline",
            harmless = "noix de coco,noix de muscade,noix de beurre,noix de saint jacques"
        ),
        Group(
            names = "laitage,produit laitier,produits laitiers,lactose",
            members = "lait,beurre,fromage,crème,yaourt,yogourt,parmesan,mozzarella,emmental,gruyère,comté," +
                "feta,ricotta,mascarpone",
            harmless = "lait de coco,lait d'amande,lait de soja,lait d'avoine,lait de riz,beurre de cacahuète," +
                "beurre de cacao,crème de coco,crème de tartre"
        ),
        Group(
            names = "gluten",
            members = "blé,farine,pain,chapelure,pâtes,spaghetti,nouille,orge,seigle,couscous,semoule,boulgour," +
                "épeautre,sauce soja",
            harmless = "farine de riz,farine de maïs,farine de pois chiche,nouilles de riz"
        ),
        Group(
            names = "fruits de mer,crustacé,coquillage",
            members = "crevette,gambas,crabe,homard,moule,palourde,huître,saint jacques,écrevisse,langoustine," +
                "calmar,poulpe"
        ),
        Group(names = "poisson", members = "saumon,thon,cabillaud,morue,anchois,sardine,truite,maquereau,merlu"),
        Group(
            names = "viande",
            members = "bœuf,porc,poulet,agneau,dinde,canard,veau,jambon,bacon,lardon,saucisse,chorizo,saucisson"
        ),
        Group(names = "porc", members = "jambon,bacon,lardon,saucisse,chorizo,saucisson,saindoux"),
        Group(names = "œuf", members = "mayonnaise,meringue,aïoli")
    )

    private val spanish = listOf(
        Group(
            names = "frutos secos,nuez,nueces",
            members = "nuez,nueces,almendra,avellana,anacardo,pecana,pistacho,macadamia,piñón,cacahuete," +
                "cacahuate,maní,castaña,praliné,mazapán",
            harmless = "nuez moscada"
        ),
        Group(
            names = "lácteo,producto lácteo,productos lácteos,lactosa",
            members = "leche,mantequilla,queso,nata,crema,yogur,parmesano,mozzarella,cheddar,feta,ricotta," +
                "requesón,mascarpone",
            harmless = "leche de coco,leche de almendras,leche de soja,leche de avena,leche de arroz," +
                "mantequilla de cacahuete,manteca de cacao,crema de cacahuete"
        ),
        Group(
            names = "gluten",
            members = "trigo,harina,pan,pan rallado,pasta,espagueti,fideo,cebada,centeno,cuscús,sémola,bulgur," +
                "espelta,salsa de soja",
            harmless = "harina de arroz,harina de maíz,harina de garbanzo,fideos de arroz"
        ),
        Group(
            names = "marisco",
            members = "gamba,camarón,langostino,cangrejo,langosta,bogavante,mejillón,almeja,ostra,vieira,cigala," +
                "calamar,pulpo"
        ),
        Group(
            names = "pescado",
            members = "salmón,atún,bacalao,anchoa,boquerón,sardina,trucha,caballa,merluza,lubina"
        ),
        Group(
            names = "carne",
            members = "ternera,res,cerdo,pollo,cordero,pavo,pato,jamón,beicon,tocino,salchicha,chorizo,salami"
        ),
        Group(names = "cerdo", members = "jamón,beicon,tocino,salchicha,chorizo,salami,panceta"),
        Group(names = "huevo", members = "mayonesa,merengue,alioli")
    )

    /** The groups that [phrase] (folded words) names. */
    fun named(phrase: List<String>, language: AppLanguage): List<Group> {
        val groups = when (language) {
            AppLanguage.EN -> english
            AppLanguage.FR -> french
            AppLanguage.ES -> spanish
        }
        return groups.filter { group -> group.names.any { Normalizer.samePhrase(it, phrase, language) } }
    }
}
