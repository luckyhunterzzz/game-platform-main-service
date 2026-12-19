package com.gameplatform.mainservice.recognition.controller;

import com.gameplatform.mainservice.recognition.dto.response.AttackRow;
import com.gameplatform.mainservice.recognition.dto.response.ScanResponse;
import com.gameplatform.mainservice.recognition.exception.RecognitionUnavailableException;
import com.gameplatform.mainservice.recognition.service.RecognitionService;
import com.gameplatform.mainservice.security.SecurityConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.util.List;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AdminRecognitionController.class)
@Import(SecurityConfig.class)
@WithMockUser(roles = "admin")
class AdminRecognitionControllerTest {
    private static final String SCAN = "/api/v1/admin/recognition/scan";
    private final MockMultipartFile file = new MockMultipartFile("file", "test.png", "image/png", new byte[]{1});

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private RecognitionService recognitionService;

    @Test
    void returnsOriginalTextIncludingWhitespace() throws Exception {
        String text = " か ず は 62 Алексей\n\n*SAKURA* 65 Breken\n";
        when(recognitionService.scan(file)).thenReturn(new ScanResponse("test.png", 1177, 2560, 1,
                "TESSERACT", List.of("eng", "rus", "jpn"), 2500, text,
                List.of(new AttackRow(null, 62, "Алексей", null, null, null))));

        mvc.perform(multipart(SCAN).file(file))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rawText").value(text))
                .andExpect(jsonPath("$.rows[0].leftName").isEmpty())
                .andExpect(jsonPath("$.rows[0].score").value(62))
                .andExpect(jsonPath("$.rows[0].rightName").value("Алексей"))
                .andExpect(jsonPath("$.engine").value("TESSERACT"))
                .andExpect(jsonPath("$.languages[2]").value("jpn"))
                .andExpect(jsonPath("$.processingTimeMs").value(2500));
    }

    @Test
    @WithMockUser(roles = "user")
    void deniesNonAdmins() throws Exception {
        mvc.perform(multipart(SCAN).file(file)).andExpect(status().isForbidden());
        verifyNoInteractions(recognitionService);
    }

    @Test
    void requiresExactlyOneFile() throws Exception {
        mvc.perform(multipart(SCAN)).andExpect(status().isBadRequest());
        mvc.perform(multipart(SCAN).file(file).file(file)).andExpect(status().isBadRequest());
        mvc.perform(multipart(SCAN).file(file).file("extra", new byte[]{1})).andExpect(status().isBadRequest());
        verifyNoInteractions(recognitionService);
    }

    @Test
    void reportsUploadLimit() throws Exception {
        when(recognitionService.scan(file)).thenThrow(new MaxUploadSizeExceededException(5000000));
        mvc.perform(multipart(SCAN).file(file)).andExpect(status().isPayloadTooLarge());
    }

    @Test
    void reportsUnavailableEngine() throws Exception {
        when(recognitionService.scan(file)).thenThrow(new RecognitionUnavailableException("Missing OCR model: jpn"));
        mvc.perform(multipart(SCAN).file(file))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message").value("Missing OCR model: jpn"));
    }
}
