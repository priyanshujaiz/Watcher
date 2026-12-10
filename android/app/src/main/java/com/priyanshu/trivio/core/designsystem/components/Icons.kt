package com.priyanshu.trivio.core.designsystem.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.DataObject
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.ui.graphics.vector.ImageVector
import com.priyanshu.trivio.data.model.Category

/** One icon per interview category, used everywhere the category appears. */
val Category.icon: ImageVector
    get() = when (this) {
        Category.DSA -> Icons.Rounded.DataObject
        Category.PROJECTS -> Icons.Rounded.FolderOpen
        Category.SYSTEM_DESIGN -> Icons.Rounded.Hub
        Category.ARCHITECTURE -> Icons.Rounded.AccountTree
        Category.BEHAVIORAL -> Icons.Rounded.Groups
        Category.WHAT_IF -> Icons.Rounded.Bolt
    }
