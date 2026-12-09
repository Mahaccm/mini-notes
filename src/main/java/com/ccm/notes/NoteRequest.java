package com.ccm.notes;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// What the browser may send when creating/updating a note.
// Values are trimmed here, BEFORE validation runs, so "   " counts as blank.
// Length limits count UTF-16 characters, the same way the browser's maxlength does.
public record NoteRequest(
        @NotBlank(message = "Title is required")
        @Size(max = NoteRequest.TITLE_MAX, message = "Title must be at most 200 characters")
        String title,

        @Size(max = NoteRequest.DESCRIPTION_MAX, message = "Description must be at most 10000 characters")
        String description) {

    public static final int TITLE_MAX = 200;
    public static final int DESCRIPTION_MAX = 10_000;

    public NoteRequest {
        title = title == null ? null : title.strip();
        description = description == null ? "" : description.strip();
    }
}
