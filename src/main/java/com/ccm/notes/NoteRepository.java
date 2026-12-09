package com.ccm.notes;

import org.springframework.data.jpa.repository.JpaRepository;

// Spring writes all the SQL for us:
// findAll() = SELECT, save() = INSERT / UPDATE, deleteById() = DELETE
public interface NoteRepository extends JpaRepository<Note, Long> {
}
