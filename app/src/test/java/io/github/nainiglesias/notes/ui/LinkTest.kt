package io.github.nainiglesias.notes.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class LinkTest {
    @Test fun kinds() {
        assertEquals(Link.Note("proyectos/web"), Link.of("note:proyectos%2Fweb", "index"))
        assertEquals(Link.Anchor("#data-preparation"), Link.of("#data-preparation", "index"))
        assertEquals(Link.Web("https://github.com/x"), Link.of("https://github.com/x", "index"))
        assertEquals(Link.Note("proyectos/b", "#setup"), Link.of("b.md#setup", "proyectos/a"))
        assertEquals(Link.Note("c"), Link.of("../c.md", "proyectos/a"))
        assertEquals(Link.Unknown("img/a.png"), Link.of("img/a.png", "index"))
    }
}
