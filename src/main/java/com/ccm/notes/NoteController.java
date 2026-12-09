package com.ccm.notes;

import java.util.List;
import java.util.Map;
import java.util.Optional;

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
import org.springframework.web.bind.annotation.RestController;

// The 4 REST API endpoints. The frontend (script.js) calls these.
@RestController
@RequestMapping("/api/notes")
public class NoteController {

    private final NoteRepository repository;

    public NoteController(NoteRepository repository) {
        this.repository = repository;
    }

    // GET /api/notes -> all notes
    @GetMapping
    public List<Note> getNotes() {
        System.out.println("\n[BACKEND]  GET /api/notes -> frontend is asking for all notes");
        List<Note> notes = repository.findAll(Sort.by(Sort.Direction.DESC, "id"));
        System.out.println("[DATABASE] SELECT -> found " + notes.size() + " note(s) in PostgreSQL");
        return notes;
    }

    // POST /api/notes -> add a note
    @PostMapping
    public ResponseEntity<?> addNote(@RequestBody Note input) {
        System.out.println("\n[BACKEND]  POST /api/notes -> received from frontend: " + input.getTitle());
        String title = clean(input.getTitle());
        if (title.isEmpty()) {
            System.out.println("[BACKEND]  Title is empty -> rejected (400), nothing saved");
            return ResponseEntity.badRequest().body(Map.of("error", "Title is required"));
        }

        Note note = new Note();
        note.setTitle(title);
        note.setDescription(clean(input.getDescription()));
        Note saved = repository.save(note);

        System.out.println("[DATABASE] INSERT -> saved as new row with id = " + saved.getId());
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    // PUT /api/notes/{id} -> edit a note
    @PutMapping("/{id}")
    public ResponseEntity<?> updateNote(@PathVariable("id") Long id, @RequestBody Note input) {
        System.out.println("\n[BACKEND]  PUT /api/notes/" + id + " -> received from frontend: " + input.getTitle());
        String title = clean(input.getTitle());
        if (title.isEmpty()) {
            System.out.println("[BACKEND]  Title is empty -> rejected (400), nothing changed");
            return ResponseEntity.badRequest().body(Map.of("error", "Title is required"));
        }

        Optional<Note> existing = repository.findById(id);
        if (existing.isEmpty()) {
            System.out.println("[DATABASE] UPDATE -> no row with id = " + id + " (404)");
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Note not found"));
        }

        Note note = existing.get();
        note.setTitle(title);
        note.setDescription(clean(input.getDescription()));
        Note saved = repository.save(note);

        System.out.println("[DATABASE] UPDATE -> row id = " + id + " changed");
        return ResponseEntity.ok(saved);
    }

    // DELETE /api/notes/{id} -> delete a note
    @DeleteMapping("/{id}")
    public ResponseEntity<?> deleteNote(@PathVariable("id") Long id) {
        System.out.println("\n[BACKEND]  DELETE /api/notes/" + id + " -> frontend wants to delete it");
        if (!repository.existsById(id)) {
            System.out.println("[DATABASE] DELETE -> no row with id = " + id + " (404)");
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Note not found"));
        }

        repository.deleteById(id);
        System.out.println("[DATABASE] DELETE -> row id = " + id + " removed from PostgreSQL");
        return ResponseEntity.ok(Map.of("message", "Note deleted"));
    }

    // Turns null into "" and removes extra spaces at the start and end
    private String clean(String value) {
        return value == null ? "" : value.trim();
    }
}
