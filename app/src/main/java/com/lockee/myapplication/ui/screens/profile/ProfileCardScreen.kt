import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.lockee.myapplication.security.model.Profile

/**
 * Backward compatibility bridge for existing ProfileCard callers.
 * Delegates to the standardized reusable component in ui.components.ProfileCard.
 */
@Composable
fun ProfileCard(
    profile: Profile,
    isActive: Boolean,
    onEdit: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    com.lockee.myapplication.ui.components.ProfileCard(
        profile = profile,
        isActive = isActive,
        onEdit = onEdit,
        onClick = onClick,
        modifier = modifier
    )
}
