package com.ccm.notes;

import org.slf4j.MDC;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;

// The REST API. Every /api/notes route requires a logged-in session (see SecurityConfig).
// NOTE: this is a single-account learning app. Notes are not owned by users.
// Nothing here logs note titles or descriptions; the request logging filter records the note id.
@RestController
@RequestMapping("/api/notes")
public class NoteController {

    static final int DEFAULT_PAGE_SIZE = 20;
    static final int MAX_PAGE_SIZE = 100;

    private final NoteRepository repository;

    public NoteController(NoteRepository repository) {
        this.repository = repository;
    }

    // GET /api/notes?page=0&size=20 -> one page, newest first. size is capped at 100.
    @GetMapping
    public NotePageResponse list(@RequestParam(name = "page", defaultValue = "0") int page,
                                 @RequestParam(name = "size", defaultValue = "" + DEFAULT_PAGE_SIZE) int size) {
        if (page < 0) {
            throw new InvalidRequestException("page must be 0 or greater");
        }
        if (size < 1) {
            throw new InvalidRequestException("size must be 1 or greater");
        }
        int effectiveSize = Math.min(size, MAX_PAGE_SIZE);
        // id DESC is unique, so the order is fully deterministic (newest first).
        var pageable = PageRequest.of(page, effectiveSize, Sort.by(Sort.Direction.DESC, "id"));
        return NotePageResponse.from(repository.findAll(pageable));
    }

    @PostMapping
    public ResponseEntity<NoteResponse> create(@Valid @RequestBody NoteRequest request) {
        Note note = new Note();
        note.setTitle(request.title());
        note.setDescription(request.description());
        Note saved = repository.save(note);
        MDC.put("noteId", String.valueOf(saved.getId()));
        return ResponseEntity.status(HttpStatus.CREATED).body(NoteResponse.from(saved));
    }

    @PutMapping("/{id}")
    public NoteResponse update(@PathVariable("id") Long id, @Valid @RequestBody NoteRequest request) {
        MDC.put("noteId", String.valueOf(id));
        Note note = repository.findById(id).orElseThrow(NoteNotFoundException::new);
        note.setTitle(request.title());
        note.setDescription(request.description());
        return NoteResponse.from(repository.save(note));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable("id") Long id) {
        MDC.put("noteId", String.valueOf(id));
        if (!repository.existsById(id)) {
            throw new NoteNotFoundException();
        }
        repository.deleteById(id);
        return ResponseEntity.noContent().build();
    }
}
