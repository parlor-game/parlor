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
    CaseFile(Res.drawable.print_case_file, Color(0xFF51392F)),
    Moon(Res.drawable.print_moon, Color(0xFF302E55)),
    Cards(Res.drawable.print_ember, Color(0xFF502B29)),
    Conversation(Res.drawable.print_word, Color(0xFF204BB7)),
    Wink(Res.drawable.print_cafe, Color(0xFF8D3034)),
    Tiles(Res.drawable.print_tiles, Color(0xFF105842)),
}
