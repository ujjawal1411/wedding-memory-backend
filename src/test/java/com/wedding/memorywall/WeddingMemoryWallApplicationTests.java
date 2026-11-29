package com.wedding.memorywall;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "spring.datasource.url=jdbc:h2:mem:testdb;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "app.admin.key=test-secret-key"
})
class WeddingMemoryWallApplicationTests {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void healthEndpointReturnsOk() throws Exception {
        mockMvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(content().string("OK"));
    }

    @Test
    void createGetAndAdminDeleteWishWorks() throws Exception {
        mockMvc.perform(multipart("/api/wishes")
                        .param("guestName", "Riya Sharma")
                        .param("relation", "College Friend")
                        .param("message", "Wishing you both a lifetime of happiness!"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.guestName").value("Riya Sharma"))
                .andExpect(jsonPath("$.relation").value("College Friend"));

        mockMvc.perform(get("/api/wishes"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].guestName").value("Riya Sharma"));

        mockMvc.perform(delete("/api/wishes/1")
                        .header("X-Admin-Key", "wrong-key"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(delete("/api/wishes/1")
                        .header("X-Admin-Key", "test-secret-key"))
                .andExpect(status().isNoContent());
    }
}
