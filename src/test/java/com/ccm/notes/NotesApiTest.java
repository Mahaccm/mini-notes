package com.ccm.notes;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

class NotesApiTest extends AbstractDatabaseTest {

    private Session session;

    @BeforeEach
    void logIn() throws Exception {
        session = login();
    }

    private ResultActions createNote(String json) throws Exception {
        return mvc.perform(session.apply(post("/api/notes")).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private static String json(String title, String description) {
        return "{\"title\":\"" + title + "\",\"description\":\"" + description + "\"}";
    }

    // ---------- create / list / update / delete ----------

    @Test
    void createListUpdateDeleteHappyPath() throws Exception {
        String body = createNote(json("  First note  ", "  hello  ")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.title").value("First note"))       // trimmed on the server
                .andExpect(jsonPath("$.description").value("hello"))
                .andReturn().getResponse().getContentAsString();
        long id = Long.parseLong(body.replaceAll(".*\"id\":(\\d+).*", "$1"));

        mvc.perform(session.apply(get("/api/notes"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].title").value("First note"))
                .andExpect(jsonPath("$.totalItems").value(1));

        mvc.perform(session.apply(put("/api/notes/" + id)).contentType(MediaType.APPLICATION_JSON)
                        .content(json("Changed", "new text")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.title").value("Changed"));
        assertThat(notes.findById(id)).get().extracting(Note::getTitle).isEqualTo("Changed");

        mvc.perform(session.apply(delete("/api/notes/" + id))).andExpect(status().isNoContent());
        assertThat(notes.count()).isZero();
    }

    @Test
    void descriptionIsOptional() throws Exception {
        createNote("{\"title\":\"only title\"}").andExpect(status().isCreated())
                .andExpect(jsonPath("$.description").value(""));
    }

    // ---------- validation ----------

    @Test
    void blankTitleIsRejectedWithReadableError() throws Exception {
        for (String bad : new String[] {"{\"title\":\"\"}", "{\"title\":\"     \"}", "{}", "{\"title\":null}"}) {
            createNote(bad).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.status").value(400))
                    .andExpect(jsonPath("$.message").value("Title is required"))
                    .andExpect(jsonPath("$.fieldErrors.title").value("Title is required"));
        }
        assertThat(notes.count()).isZero();
    }

    @Test
    void titleLimitIs200Characters() throws Exception {
        createNote(json("a".repeat(200), "")).andExpect(status().isCreated());
        createNote(json("a".repeat(201), "")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.title").value("Title must be at most 200 characters"));
        // spaces are trimmed first, so 200 chars + padding is still fine
        createNote(json("  " + "b".repeat(200) + "  ", "")).andExpect(status().isCreated());
        assertThat(notes.count()).isEqualTo(2);
    }

    @Test
    void descriptionLimitIs10000Characters() throws Exception {
        createNote(json("ok", "d".repeat(10_000))).andExpect(status().isCreated());
        createNote(json("too long", "d".repeat(10_001))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.description")
                        .value("Description must be at most 10000 characters"));
        assertThat(notes.count()).isEqualTo(1);
    }

    @Test
    void updateIsValidatedToo() throws Exception {
        Note n = new Note();
        n.setTitle("keep me");
        n.setDescription("");
        n = notes.save(n);
        mvc.perform(session.apply(put("/api/notes/" + n.getId())).contentType(MediaType.APPLICATION_JSON)
                .content(json(" ", "x"))).andExpect(status().isBadRequest());
        assertThat(notes.findById(n.getId())).get().extracting(Note::getTitle).isEqualTo("keep me");
    }

    @Test
    void malformedAndWrongTypeRequestsGetCleanErrorsWithoutInternals() throws Exception {
        createNote("{not json").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Malformed request body"))
                .andExpect(content().string(not(containsString("Exception"))))
                .andExpect(content().string(not(containsString("at com."))));
        mvc.perform(session.apply(post("/api/notes")).contentType(MediaType.TEXT_PLAIN).content("hello"))
                .andExpect(status().isUnsupportedMediaType()).andExpect(jsonPath("$.status").value(415));
        mvc.perform(session.apply(get("/api/notes/abc"))).andExpect(status().isMethodNotAllowed());
        mvc.perform(session.apply(put("/api/notes/abc")).contentType(MediaType.APPLICATION_JSON)
                .content(json("t", ""))).andExpect(status().isBadRequest())
                .andExpect(content().string(not(containsString("NumberFormat"))));
    }

    // ---------- missing notes ----------

    @Test
    void missingNoteGives404Json() throws Exception {
        mvc.perform(session.apply(put("/api/notes/999999")).contentType(MediaType.APPLICATION_JSON)
                        .content(json("t", "")))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.message").value("Note not found"));
        mvc.perform(session.apply(delete("/api/notes/999999"))).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    // ---------- pagination ----------

    private void insertNotes(int count) {
        for (int i = 1; i <= count; i++) {
            Note n = new Note();
            n.setTitle("note " + i);
            n.setDescription("");
            notes.save(n);
        }
    }

    @Test
    void defaultPageSizeIs20NewestFirst() throws Exception {
        insertNotes(25);
        mvc.perform(session.apply(get("/api/notes"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(20))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.totalItems").value(25))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.hasNext").value(true))
                .andExpect(jsonPath("$.hasPrevious").value(false))
                .andExpect(jsonPath("$.items[0].title").value("note 25"))
                .andExpect(jsonPath("$.items[19].title").value("note 6"));
        mvc.perform(session.apply(get("/api/notes?page=1"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(5))
                .andExpect(jsonPath("$.items[0].title").value("note 5"))
                .andExpect(jsonPath("$.items[4].title").value("note 1"))
                .andExpect(jsonPath("$.hasNext").value(false))
                .andExpect(jsonPath("$.hasPrevious").value(true));
    }

    @Test
    void maximumPageSizeIs100() throws Exception {
        insertNotes(105);
        mvc.perform(session.apply(get("/api/notes?size=1000"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.size").value(100))
                .andExpect(jsonPath("$.items.length()").value(100))
                .andExpect(jsonPath("$.totalPages").value(2));
        mvc.perform(session.apply(get("/api/notes?size=5&page=1"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(5))
                .andExpect(jsonPath("$.items[0].title").value("note 100"));
    }

    @Test
    void invalidPagingParametersAreRejected() throws Exception {
        mvc.perform(session.apply(get("/api/notes?size=0"))).andExpect(status().isBadRequest());
        mvc.perform(session.apply(get("/api/notes?page=-1"))).andExpect(status().isBadRequest());
        mvc.perform(session.apply(get("/api/notes?size=abc"))).andExpect(status().isBadRequest());
    }

    @Test
    void pageBeyondTheEndIsEmptyNotAnError() throws Exception {
        insertNotes(3);
        mvc.perform(session.apply(get("/api/notes?page=7"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.totalPages").value(1));
    }
}
