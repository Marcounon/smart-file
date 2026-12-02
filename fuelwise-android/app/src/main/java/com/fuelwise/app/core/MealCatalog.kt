package com.fuelwise.app.core

import com.fuelwise.app.core.DietStyle.OMNIVORE
import com.fuelwise.app.core.DietStyle.PESCATARIAN
import com.fuelwise.app.core.DietStyle.VEGAN
import com.fuelwise.app.core.DietStyle.VEGETARIAN
import com.fuelwise.app.core.MealSlot.BREAKFAST
import com.fuelwise.app.core.MealSlot.DINNER
import com.fuelwise.app.core.MealSlot.LUNCH
import com.fuelwise.app.core.Tag.COMPLEX_CARBS
import com.fuelwise.app.core.Tag.HIGH_FIBER
import com.fuelwise.app.core.Tag.HIGH_PROTEIN
import com.fuelwise.app.core.Tag.LEAN
import com.fuelwise.app.core.Tag.LOW_CARB
import com.fuelwise.app.core.Tag.LOW_SAT_FAT
import com.fuelwise.app.core.Tag.MAGNESIUM
import com.fuelwise.app.core.Tag.MEDITERRANEAN
import com.fuelwise.app.core.Tag.OMEGA3
import com.fuelwise.app.core.Tag.POLYPHENOLS
import com.fuelwise.app.core.Tag.POST_WORKOUT
import com.fuelwise.app.core.Tag.QUICK

/**
 * One serving of a meal. Macros are approximate values for the listed
 * ingredients; the planner scales servings to fit the day's target.
 */
data class Recipe(
    val id: String,
    val name: String,
    val slot: MealSlot,
    val kcal: Int,
    val proteinG: Int,
    val carbsG: Int,
    val fatG: Int,
    val fiberG: Int,
    /** The strictest diet this recipe fits. Vegan fits everyone; omnivore only omnivores. */
    val diet: DietStyle,
    val tags: Set<Tag>,
    val ingredients: String,
) {
    fun fits(style: DietStyle): Boolean = when (style) {
        OMNIVORE -> true
        PESCATARIAN -> diet != OMNIVORE
        VEGETARIAN -> diet == VEGETARIAN || diet == VEGAN
        VEGAN -> diet == VEGAN
    }
}

object MealCatalog {

    private fun r(
        id: String, name: String, slot: MealSlot, kcal: Int, p: Int, c: Int, f: Int, fiber: Int,
        diet: DietStyle, ingredients: String, vararg tags: Tag,
    ) = Recipe(id, name, slot, kcal, p, c, f, fiber, diet, tags.toSet(), ingredients)

    val all: List<Recipe> = listOf(
        // ---------- Breakfast ----------
        r("b01", "Greek yogurt bowl with berries and walnuts", BREAKFAST, 420, 30, 38, 17, 7, VEGETARIAN,
            "250 g 2% Greek yogurt, 150 g mixed berries, 20 g walnuts, 30 g oats, honey",
            HIGH_PROTEIN, POLYPHENOLS, OMEGA3, QUICK, MEDITERRANEAN),
        r("b02", "Veggie omelette with wholegrain toast", BREAKFAST, 450, 30, 30, 23, 6, VEGETARIAN,
            "3 eggs, spinach, peppers, mushrooms, 30 g feta, 1 slice wholegrain toast",
            HIGH_PROTEIN, LOW_CARB, MAGNESIUM),
        r("b03", "Overnight oats with whey and chia", BREAKFAST, 520, 36, 62, 14, 11, VEGETARIAN,
            "70 g oats, 1 scoop whey, 15 g chia, 250 ml milk, banana",
            HIGH_PROTEIN, HIGH_FIBER, COMPLEX_CARBS, POST_WORKOUT, OMEGA3),
        r("b04", "Smoked salmon and avocado on rye", BREAKFAST, 460, 27, 34, 24, 9, PESCATARIAN,
            "80 g smoked salmon, 1/2 avocado, 2 slices rye, lemon, capers",
            OMEGA3, HIGH_FIBER, MEDITERRANEAN, QUICK),
        r("b05", "Egg white and turkey breakfast burrito", BREAKFAST, 480, 42, 44, 14, 8, OMNIVORE,
            "200 g egg whites, 80 g turkey breast, black beans, salsa, wholewheat tortilla",
            HIGH_PROTEIN, LOW_SAT_FAT, POST_WORKOUT, HIGH_FIBER),
        r("b06", "Cottage cheese with pineapple and pumpkin seeds", BREAKFAST, 350, 32, 28, 12, 3, VEGETARIAN,
            "250 g low-fat cottage cheese, 120 g pineapple, 20 g pumpkin seeds",
            HIGH_PROTEIN, LEAN, MAGNESIUM, QUICK),
        r("b07", "Tofu scramble with black beans and spinach", BREAKFAST, 430, 30, 32, 20, 12, VEGAN,
            "200 g firm tofu, 100 g black beans, spinach, turmeric, 1 slice wholegrain toast",
            HIGH_PROTEIN, HIGH_FIBER, MAGNESIUM, LOW_SAT_FAT),
        r("b08", "Steel-cut oats with blueberries and almonds", BREAKFAST, 410, 14, 60, 13, 10, VEGAN,
            "60 g steel-cut oats, 100 g blueberries, 20 g almonds, cinnamon, soy milk",
            HIGH_FIBER, COMPLEX_CARBS, POLYPHENOLS, LOW_SAT_FAT, MAGNESIUM),
        r("b09", "Protein pancakes with banana", BREAKFAST, 540, 40, 66, 12, 7, VEGETARIAN,
            "60 g oat flour, 1 scoop whey, 2 eggs, banana, 100 g Greek yogurt",
            HIGH_PROTEIN, POST_WORKOUT, COMPLEX_CARBS),
        r("b10", "Green protein smoothie", BREAKFAST, 380, 32, 42, 9, 8, VEGAN,
            "1 scoop pea protein, spinach, banana, 15 g flaxseed, 300 ml soy milk",
            HIGH_PROTEIN, QUICK, OMEGA3, LOW_SAT_FAT, LEAN),
        r("b11", "Shakshuka with chickpeas", BREAKFAST, 440, 24, 38, 21, 11, VEGETARIAN,
            "2 eggs, tomato-pepper sauce, 100 g chickpeas, olive oil, parsley, pita",
            MEDITERRANEAN, HIGH_FIBER, POLYPHENOLS),
        r("b12", "Chia pudding with mango and hemp seeds", BREAKFAST, 400, 18, 40, 19, 14, VEGAN,
            "35 g chia, 250 ml soy milk, 120 g mango, 15 g hemp seeds",
            OMEGA3, HIGH_FIBER, MAGNESIUM, LOW_SAT_FAT),
        r("b13", "Chicken sausage, eggs and sweet potato hash", BREAKFAST, 510, 36, 40, 22, 6, OMNIVORE,
            "2 chicken sausages, 2 eggs, 180 g sweet potato, peppers, onion",
            HIGH_PROTEIN, POST_WORKOUT, COMPLEX_CARBS),
        r("b14", "Skyr with kiwi and high-fibre cereal", BREAKFAST, 330, 30, 42, 4, 9, VEGETARIAN,
            "250 g skyr, 2 kiwi, 30 g bran cereal",
            HIGH_PROTEIN, LEAN, HIGH_FIBER, LOW_SAT_FAT, QUICK),
        r("b15", "Peanut butter banana toast with soy yogurt", BREAKFAST, 470, 22, 56, 18, 9, VEGAN,
            "2 slices wholegrain bread, 25 g peanut butter, banana, 150 g soy yogurt",
            COMPLEX_CARBS, QUICK, MAGNESIUM),
        r("b16", "Sardines on toast with tomato", BREAKFAST, 410, 28, 30, 19, 5, PESCATARIAN,
            "1 tin sardines in olive oil, 2 slices wholegrain toast, tomato, lemon",
            OMEGA3, HIGH_PROTEIN, MEDITERRANEAN, QUICK),

        // ---------- Lunch ----------
        r("l01", "Grilled chicken quinoa bowl", LUNCH, 580, 46, 55, 18, 9, OMNIVORE,
            "150 g chicken breast, 150 g cooked quinoa, roasted veg, olive oil, lemon",
            HIGH_PROTEIN, COMPLEX_CARBS, LOW_SAT_FAT, POST_WORKOUT, MAGNESIUM),
        r("l02", "Salmon poke bowl with edamame", LUNCH, 610, 38, 62, 22, 8, PESCATARIAN,
            "130 g salmon, 150 g brown rice, edamame, cucumber, avocado, soy-ginger dressing",
            OMEGA3, HIGH_PROTEIN, COMPLEX_CARBS),
        r("l03", "Lentil and roasted vegetable salad", LUNCH, 490, 24, 60, 16, 18, VEGAN,
            "200 g cooked lentils, roasted squash and peppers, rocket, olive oil, balsamic",
            HIGH_FIBER, MEDITERRANEAN, POLYPHENOLS, LOW_SAT_FAT, MAGNESIUM),
        r("l04", "Turkey and hummus wholegrain wrap", LUNCH, 520, 40, 48, 17, 9, OMNIVORE,
            "120 g turkey breast, 40 g hummus, wholewheat wrap, salad, tomato",
            HIGH_PROTEIN, QUICK, LOW_SAT_FAT),
        r("l05", "Tuna and white bean salad", LUNCH, 460, 40, 34, 17, 11, PESCATARIAN,
            "1 tin tuna, 150 g cannellini beans, red onion, parsley, olive oil, lemon",
            HIGH_PROTEIN, HIGH_FIBER, MEDITERRANEAN, LEAN, QUICK, OMEGA3),
        r("l06", "Chicken Caesar-style salad, yogurt dressing", LUNCH, 430, 44, 18, 20, 5, OMNIVORE,
            "160 g chicken breast, romaine, 20 g parmesan, yogurt-anchovy dressing, croutons",
            HIGH_PROTEIN, LOW_CARB, LEAN),
        r("l07", "Chickpea, feta and farro Greek bowl", LUNCH, 560, 24, 68, 21, 14, VEGETARIAN,
            "150 g chickpeas, 120 g cooked farro, 40 g feta, cucumber, tomato, olives, olive oil",
            MEDITERRANEAN, HIGH_FIBER, COMPLEX_CARBS, POLYPHENOLS),
        r("l08", "Beef and broccoli with brown rice", LUNCH, 620, 44, 60, 21, 7, OMNIVORE,
            "150 g lean beef strips, broccoli, 160 g brown rice, garlic, ginger, soy",
            HIGH_PROTEIN, POST_WORKOUT, COMPLEX_CARBS),
        r("l09", "Tofu and edamame soba noodle bowl", LUNCH, 540, 32, 64, 17, 10, VEGAN,
            "150 g firm tofu, 80 g edamame, 70 g soba, cabbage, carrot, sesame dressing",
            HIGH_PROTEIN, COMPLEX_CARBS, LOW_SAT_FAT, MAGNESIUM),
        r("l10", "Black bean and sweet potato burrito bowl", LUNCH, 570, 22, 86, 15, 20, VEGAN,
            "150 g black beans, 200 g sweet potato, 100 g brown rice, salsa, 1/4 avocado",
            HIGH_FIBER, COMPLEX_CARBS, LOW_SAT_FAT, POLYPHENOLS),
        r("l11", "Prawn and avocado salad", LUNCH, 400, 34, 18, 22, 9, PESCATARIAN,
            "180 g prawns, 1/2 avocado, mixed leaves, cherry tomatoes, lime, olive oil",
            HIGH_PROTEIN, LOW_CARB, LEAN, QUICK),
        r("l12", "Chicken and vegetable soup with barley", LUNCH, 420, 36, 46, 10, 9, OMNIVORE,
            "130 g chicken breast, carrot, celery, leek, 50 g pearl barley",
            LEAN, HIGH_PROTEIN, LOW_SAT_FAT, HIGH_FIBER),
        r("l13", "Halloumi and roasted pepper couscous", LUNCH, 590, 26, 62, 26, 9, VEGETARIAN,
            "80 g halloumi, 80 g wholewheat couscous, roasted peppers, courgette, mint",
            MEDITERRANEAN, COMPLEX_CARBS),
        r("l14", "Mackerel, beetroot and new potato salad", LUNCH, 550, 30, 42, 29, 8, PESCATARIAN,
            "1 smoked mackerel fillet, 150 g new potatoes, beetroot, watercress, horseradish yogurt",
            OMEGA3, POLYPHENOLS, MEDITERRANEAN),
        r("l15", "Tempeh, kale and brown rice power bowl", LUNCH, 580, 34, 62, 22, 13, VEGAN,
            "140 g tempeh, kale, 140 g brown rice, pumpkin seeds, tahini-lemon dressing",
            HIGH_PROTEIN, HIGH_FIBER, MAGNESIUM, COMPLEX_CARBS),
        r("l16", "Egg, lentil and spinach salad", LUNCH, 450, 30, 34, 21, 12, VEGETARIAN,
            "2 eggs, 150 g puy lentils, spinach, tomato, mustard vinaigrette",
            HIGH_PROTEIN, HIGH_FIBER, LEAN, MAGNESIUM),

        // ---------- Dinner ----------
        r("d01", "Baked salmon, sweet potato and asparagus", DINNER, 640, 42, 48, 30, 9, PESCATARIAN,
            "170 g salmon fillet, 250 g sweet potato, asparagus, olive oil, lemon",
            OMEGA3, HIGH_PROTEIN, COMPLEX_CARBS, MEDITERRANEAN, MAGNESIUM),
        r("d02", "Chicken stir-fry with vegetables and rice", DINNER, 610, 48, 66, 15, 8, OMNIVORE,
            "170 g chicken breast, mixed stir-fry veg, 170 g jasmine rice, soy, garlic, ginger",
            HIGH_PROTEIN, POST_WORKOUT, LOW_SAT_FAT),
        r("d03", "Turkey chilli with kidney beans", DINNER, 560, 46, 50, 18, 16, OMNIVORE,
            "170 g lean turkey mince, kidney beans, tomatoes, peppers, 80 g brown rice",
            HIGH_PROTEIN, HIGH_FIBER, LOW_SAT_FAT, POLYPHENOLS),
        r("d04", "Lean sirloin, roast potatoes and greens", DINNER, 680, 50, 52, 28, 8, OMNIVORE,
            "180 g sirloin (fat trimmed), 250 g potatoes, broccoli, green beans, olive oil",
            HIGH_PROTEIN, POST_WORKOUT),
        r("d05", "Cod with white beans, tomato and kale", DINNER, 480, 44, 38, 15, 12, PESCATARIAN,
            "180 g cod, 150 g butter beans, cherry tomatoes, kale, olive oil, garlic",
            HIGH_PROTEIN, LEAN, MEDITERRANEAN, HIGH_FIBER, LOW_SAT_FAT),
        r("d06", "Chickpea and spinach curry with brown rice", DINNER, 590, 22, 84, 17, 17, VEGAN,
            "200 g chickpeas, spinach, tomato, light coconut milk, 140 g brown rice",
            HIGH_FIBER, COMPLEX_CARBS, MAGNESIUM, POLYPHENOLS),
        r("d07", "Prawn and vegetable wholewheat pasta", DINNER, 600, 40, 72, 15, 11, PESCATARIAN,
            "180 g prawns, 85 g wholewheat pasta, courgette, tomatoes, garlic, olive oil",
            HIGH_PROTEIN, COMPLEX_CARBS, MEDITERRANEAN, LOW_SAT_FAT),
        r("d08", "Chicken thigh tray bake with Mediterranean veg", DINNER, 580, 42, 36, 29, 9, OMNIVORE,
            "2 skinless chicken thighs, aubergine, peppers, red onion, olives, 120 g new potatoes",
            MEDITERRANEAN, HIGH_PROTEIN, POLYPHENOLS),
        r("d09", "Tofu and vegetable stir-fry with cashews", DINNER, 560, 32, 52, 25, 10, VEGAN,
            "200 g firm tofu, broccoli, peppers, pak choi, 20 g cashews, 130 g brown rice",
            HIGH_PROTEIN, MAGNESIUM, LOW_SAT_FAT, COMPLEX_CARBS),
        r("d10", "Lentil bolognese with wholewheat spaghetti", DINNER, 580, 28, 88, 11, 19, VEGAN,
            "150 g cooked lentils, tomato sauce, mushrooms, carrot, 85 g wholewheat spaghetti",
            HIGH_FIBER, COMPLEX_CARBS, LOW_SAT_FAT, POLYPHENOLS, MEDITERRANEAN),
        r("d11", "Zucchini noodles with turkey meatballs", DINNER, 440, 42, 22, 20, 7, OMNIVORE,
            "180 g turkey meatballs, spiralised courgette, tomato sauce, basil, 15 g parmesan",
            HIGH_PROTEIN, LOW_CARB, LEAN),
        r("d12", "Trout with lentils and roasted beetroot", DINNER, 570, 44, 44, 23, 13, PESCATARIAN,
            "170 g trout fillet, 150 g puy lentils, beetroot, dill, yogurt",
            OMEGA3, HIGH_PROTEIN, HIGH_FIBER, POLYPHENOLS, MEDITERRANEAN),
        r("d13", "Paneer and pea curry with wholewheat roti", DINNER, 620, 32, 54, 30, 10, VEGETARIAN,
            "120 g paneer, peas, tomato-onion masala, spinach, 2 wholewheat roti",
            HIGH_PROTEIN, COMPLEX_CARBS),
        r("d14", "Stuffed peppers with quinoa and black beans", DINNER, 500, 22, 70, 14, 17, VEGAN,
            "2 peppers, 120 g cooked quinoa, 120 g black beans, sweetcorn, tomato, cumin",
            HIGH_FIBER, LEAN, LOW_SAT_FAT, MAGNESIUM, POLYPHENOLS),
        r("d15", "Greek-style baked eggs with feta and greens", DINNER, 470, 30, 26, 27, 8, VEGETARIAN,
            "3 eggs, spinach, chard, 40 g feta, tomatoes, 1 slice sourdough",
            LOW_CARB, MEDITERRANEAN, MAGNESIUM),
        r("d16", "Tuna steak with bean salad and new potatoes", DINNER, 560, 50, 46, 18, 11, PESCATARIAN,
            "180 g tuna steak, mixed bean salad, 180 g new potatoes, olive oil, herbs",
            HIGH_PROTEIN, HIGH_FIBER, LOW_SAT_FAT, MEDITERRANEAN),
    )

    private val byId = all.associateBy { it.id }
    fun find(id: String): Recipe? = byId[id]
}
