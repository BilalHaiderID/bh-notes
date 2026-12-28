package com.bhnotes.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bhnotes.app.model.CategoryWithCount
import com.bhnotes.app.model.NoteFilter

@Composable
fun CategoryChipRow(
    categories: List<CategoryWithCount>,
    selectedFilter: NoteFilter,
    onSelectFilter: (NoteFilter) -> Unit,
    onManageCategories: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "filter_all") {
            FilterChip(
                selected = selectedFilter is NoteFilter.All,
                onClick = { onSelectFilter(NoteFilter.All) },
                label = { Text("All", maxLines = 1) },
            )
        }

        item(key = "filter_uncategorized") {
            FilterChip(
                selected = selectedFilter is NoteFilter.Uncategorized,
                onClick = { onSelectFilter(NoteFilter.Uncategorized) },
                label = { Text("Uncategorized", maxLines = 1) },
            )
        }

        items(
            items = categories,
            key = { "cat_${it.id}" },
        ) { category ->
            val isSelected = selectedFilter is NoteFilter.ByCategory &&
                selectedFilter.categoryId == category.id
            FilterChip(
                selected = isSelected,
                onClick = { onSelectFilter(NoteFilter.ByCategory(category.id)) },
                label = {
                    Text(
                        text = category.name,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
            )
        }

        item(key = "manage_categories") {
            AssistChip(
                onClick = onManageCategories,
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                },
                label = { Text("Manage", maxLines = 1) },
            )
        }
    }
}
