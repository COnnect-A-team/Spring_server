package com.c0nnect.nutripick.domain.user.model;

import com.c0nnect.nutripick.domain.comparison_list.model.NutrientCode;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Locale;

public record NutrientSelection(
        @NotNull NutrientCode nutrientCode,
        Priority priority,
        @NotNull Direction direction,
        @NotNull Integer selectionOrder
) {
    public NutrientSelection {
        if (priority == null) {
            priority = Priority.NORMAL;
        }
    }

    public enum Priority { LOW, NORMAL, HIGH }

    public enum Direction { HIGHER, LOWER }
}
