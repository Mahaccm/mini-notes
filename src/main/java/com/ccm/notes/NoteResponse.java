package com.ccm.notes;

// What the API returns for one note.
public record NoteResponse(Long id, String title, String description) {

    static NoteResponse from(Note note) {
        return new NoteResponse(note.getId(), note.getTitle(),
                note.getDescription() == null ? "" : note.getDescription());
    }
}
