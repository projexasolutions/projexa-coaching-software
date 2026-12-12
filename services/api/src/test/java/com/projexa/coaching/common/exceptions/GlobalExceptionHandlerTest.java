package com.projexa.coaching.common.exceptions;

import com.projexa.coaching.common.responses.ApiResponse;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.BindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class GlobalExceptionHandlerTest {
    @Test
    void requestValidationErrorsReturnBadRequestWithFieldDetails() {
        BindingResult bindingResult = new BeanPropertyBindingResult(new Object(), "signup");
        bindingResult.addError(new FieldError("signup", "password", "must be at least 12 characters"));
        MethodArgumentNotValidException exception = mock(MethodArgumentNotValidException.class);
        when(exception.getBindingResult()).thenReturn(bindingResult);

        ResponseEntity<ApiResponse<Void>> response = new GlobalExceptionHandler().validation(exception);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertEquals("VALIDATION_ERROR", response.getBody().error().code());
        assertTrue(response.getBody().error().message().contains("password"));
    }
}
