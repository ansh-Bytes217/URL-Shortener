package com.example.shortener.web;

import com.example.shortener.analytics.ClickEventPublisher;
import com.example.shortener.service.ShortUrlService;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.when;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

class ShortUrlControllerTest {

    private final ShortUrlService service = mock(ShortUrlService.class);
    private final ClickEventPublisher clickEventPublisher = mock(ClickEventPublisher.class);
    private final MockMvc mockMvc = standaloneSetup(new ShortUrlController(service, clickEventPublisher))
            .setControllerAdvice(new ApiExceptionHandler())
            .build();

    @Test
    void doesNotTreatStaticIndexAsAShortCode() throws Exception {
        mockMvc.perform(get("/index.html"))
                .andExpect(status().isNotFound());

        verifyNoInteractions(service);
    }

    @Test
    void rejectsAliasAvailabilityRequestsWithoutAnAlias() throws Exception {
        mockMvc.perform(get("/api/links/availability"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(service);
    }

    @Test
    void mapsDatabaseUniquenessFailuresToConflict() throws Exception {
        when(service.create("https://example.com", "taken", null))
                .thenThrow(new DataIntegrityViolationException("unique constraint violation"));

        mockMvc.perform(post("/api/links")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"https://example.com\",\"alias\":\"taken\"}"))
                .andExpect(status().isConflict());
    }
}
