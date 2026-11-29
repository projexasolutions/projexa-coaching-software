package com.projexa.coaching.examinations.controller;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class QuestionBankControllerTest {
  @Test
  void duplicateOptionTextIsRejectedBeforeWrites() {
    JdbcTemplate db=mock(JdbcTemplate.class);
    when(db.queryForObject(anyString(),eq(Integer.class),any(Object[].class))).thenReturn(1);
    QuestionBankController controller=new QuestionBankController(db);
    var options=java.util.List.of(new QuestionBankController.Option("same",true),new QuestionBankController.Option(" SAME ",false));
    var q=new QuestionBankController.Question(java.util.UUID.randomUUID(),"Test question","MCQ_SINGLE","MEDIUM","T","C",1,options);
    assertThrows(IllegalArgumentException.class,()->controller.create(q));
    verify(db,never()).update(anyString(),any(Object[].class));
  }
}