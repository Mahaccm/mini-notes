package com.ccm.notes;

import java.util.List;

import org.springframework.data.domain.Page;

// One page of notes. "page" is 0-based. Notes are ordered newest first (highest id first).
public record NotePageResponse(
        List<NoteResponse> items,
        int page,
        int size,
        long totalItems,
        int totalPages,
        boolean hasPrevious,
        boolean hasNext) {

    static NotePageResponse from(Page<Note> p) {
        return new NotePageResponse(
                p.getContent().stream().map(NoteResponse::from).toList(),
                p.getNumber(), p.getSize(), p.getTotalElements(), p.getTotalPages(),
                p.hasPrevious(), p.hasNext());
    }
}
