package com.parlor.designsystem.icons

import androidx.compose.ui.graphics.Color
import org.jetbrains.compose.resources.DrawableResource
import parlor.shared.design_system.generated.resources.Res
import parlor.shared.design_system.generated.resources.print_cafe
import parlor.shared.design_system.generated.resources.print_case_file
import parlor.shared.design_system.generated.resources.print_ember
import parlor.shared.design_system.generated.resources.print_moon
import parlor.shared.design_system.generated.resources.print_tiles
import parlor.shared.design_system.generated.resources.print_word

/** Original vector prints. Physical objects retain their orientation in both layout directions. */
enum class ParlorArtwork(val cover: DrawableResource, val pigment: Color) {
    CaseFile(Res.drawable.print_case_file, Color(0xFFFFC453)),
    Moon(Res.drawable.print_moon, Color(0xFFA994FF)),
    Cards(Res.drawable.print_ember, Color(0xFFFF795E)),
    Conversation(Res.drawable.print_word, Color(0xFF69CBFF)),
    Wink(Res.drawable.print_cafe, Color(0xFFFF92BF)),
    Tiles(Res.drawable.print_tiles, Color(0xFF60E5B8)),
}
