package fr.monbudgetcourses.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.BakeryDining
import androidx.compose.material.icons.rounded.CardGiftcard
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.ChildCare
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Eco
import androidx.compose.material.icons.rounded.Egg
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Kitchen
import androidx.compose.material.icons.rounded.LocalCafe
import androidx.compose.material.icons.rounded.LocalDrink
import androidx.compose.material.icons.rounded.LocalPharmacy
import androidx.compose.material.icons.rounded.Pets
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.SetMeal
import androidx.compose.material.icons.rounded.ShoppingBasket
import androidx.compose.material.icons.rounded.Soap
import androidx.compose.material.icons.rounded.WineBar
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import fr.monbudgetcourses.data.db.CategoryEntity

object CategoryVisuals {
    val icons: List<Pair<String, ImageVector>> = listOf(
        "eco" to Icons.Rounded.Eco,
        "meat" to Icons.Rounded.SetMeal,
        "dairy" to Icons.Rounded.Egg,
        "bakery" to Icons.Rounded.BakeryDining,
        "drink" to Icons.Rounded.LocalDrink,
        "grocery" to Icons.Rounded.ShoppingBasket,
        "frozen" to Icons.Rounded.AcUnit,
        "hygiene" to Icons.Rounded.Soap,
        "cleaning" to Icons.Rounded.CleaningServices,
        "other" to Icons.Rounded.Category,
        "pets" to Icons.Rounded.Pets,
        "baby" to Icons.Rounded.ChildCare,
        "home" to Icons.Rounded.Home,
        "health" to Icons.Rounded.LocalPharmacy,
        "wine" to Icons.Rounded.WineBar,
        "coffee" to Icons.Rounded.LocalCafe,
        "kitchen" to Icons.Rounded.Kitchen,
        "gift" to Icons.Rounded.CardGiftcard,
        "restaurant" to Icons.Rounded.Restaurant,
        "car" to Icons.Rounded.DirectionsCar,
    )
    private val map = icons.toMap()

    val palette: List<Long> = listOf(
        0xFF43A047, 0xFFE5735F, 0xFF5B9BD5, 0xFFC99A5B, 0xFF26A6B8, 0xFFF0A030, 0xFF7FB8E6,
        0xFFAB6FC9, 0xFF7E949F, 0xFF9E8576, 0xFFEC6FA0, 0xFF2E7D32, 0xFF00897B, 0xFF6D4C41, 0xFF3949AB,
    )

    fun icon(key: String?): ImageVector = map[key] ?: Icons.Rounded.Category
    val uncategorizedColor = Color(0xFF9AA59E)
}

fun CategoryEntity?.color(): Color = this?.let { Color(it.colorArgb) } ?: CategoryVisuals.uncategorizedColor
fun CategoryEntity?.displayName(): String = this?.name ?: "Non classé"

@Composable
fun CategoryBadge(category: CategoryEntity?, modifier: Modifier = Modifier, size: Dp = 40.dp, circle: Boolean = false) {
    val c = category.color()
    Box(
        modifier = modifier
            .size(size)
            .background(c.copy(alpha = 0.16f), if (circle) CircleShape else RoundedCornerShape(size * 0.32f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            CategoryVisuals.icon(category?.iconKey),
            contentDescription = category.displayName(),
            tint = if (MaterialTheme.colorScheme.background.luminanceIsDark()) c.lighten() else c.darken(),
            modifier = Modifier.size(size * 0.55f),
        )
    }
}

private fun Color.luminanceIsDark(): Boolean = (0.299f * red + 0.587f * green + 0.114f * blue) < 0.5f
private fun Color.darken(f: Float = 0.82f) = Color(red * f, green * f, blue * f, alpha)
private fun Color.lighten(f: Float = 0.25f) = Color(red + (1 - red) * f, green + (1 - green) * f, blue + (1 - blue) * f, alpha)
