package com.an.controller;

import com.an.common.ApiResponseAdvice;
import com.an.common.GlobalExceptionController;
import com.an.service.AP3000Service;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.nio.ByteBuffer;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AP3000ControllerTest {

    private static MockMvc mockMvc(AP3000Service service) {
        AP3000Controller controller = new AP3000Controller();
        ReflectionTestUtils.setField(controller, "ap3000Service", service);
        return MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new ApiResponseAdvice(), new GlobalExceptionController())
                .build();
    }

    @Test
    void sendBindsRawBodyAndReturnsResponsePayloadAsBase64() throws Exception {
        AP3000Service service = mock(AP3000Service.class);
        AtomicReference<byte[]> receivedPayload = new AtomicReference<>();
        when(service.send(eq(1), eq((byte) 0x87), any(ByteBuffer.class))).thenAnswer(invocation -> {
            ByteBuffer buffer = invocation.getArgument(2);
            byte[] bytes = new byte[buffer.remaining()];
            buffer.get(bytes);
            receivedPayload.set(bytes);
            return new byte[]{1, 2, 3};
        });

        MockMvc mockMvc = mockMvc(service);
        MvcResult result = mockMvc.perform(post("/send")
                        .param("pileCode", "1")
                        .param("command", "-121")
                        .contentType(MediaType.APPLICATION_OCTET_STREAM)
                        .content(new byte[]{9, 8}))
                .andExpect(request().asyncStarted())
                .andReturn();
        mockMvc.perform(asyncDispatch(result))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data").value("AQID"));

        assertArrayEquals(new byte[]{9, 8}, receivedPayload.get());
    }

    @Test
    void temporaryQRCodeBindsRawBody() throws Exception {
        AP3000Service service = mock(AP3000Service.class);
        AtomicReference<byte[]> receivedPayload = new AtomicReference<>();
        when(service.temporaryQRCode(eq(2), any(ByteBuffer.class))).thenAnswer(invocation -> {
            ByteBuffer buffer = invocation.getArgument(1);
            byte[] bytes = new byte[buffer.remaining()];
            buffer.get(bytes);
            receivedPayload.set(bytes);
            return (byte) 0;
        });

        MockMvc mockMvc = mockMvc(service);
        MvcResult result = mockMvc.perform(post("/temporaryQRCode")
                        .param("pileCode", "2")
                        .contentType(MediaType.APPLICATION_OCTET_STREAM)
                        .content(new byte[]{4, 5, 6}))
                .andExpect(request().asyncStarted())
                .andReturn();
        mockMvc.perform(asyncDispatch(result))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data").value(0));

        assertArrayEquals(new byte[]{4, 5, 6}, receivedPayload.get());
    }
}
