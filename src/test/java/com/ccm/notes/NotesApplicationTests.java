package com.ccm.notes;

import org.junit.jupiter.api.Test;

// Extends AbstractDatabaseTest so the app starts against the isolated test database only.
// (A bare @SpringBootTest would use the "local" profile, i.e. your real notes database.)
class NotesApplicationTests extends AbstractDatabaseTest {

	@Test
	void contextLoads() {
	}

}
