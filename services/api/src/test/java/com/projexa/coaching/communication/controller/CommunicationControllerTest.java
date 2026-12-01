package com.projexa.coaching.communication.controller;

import com.projexa.coaching.common.tenant.TenantContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.core.Authentication;
import java.lang.reflect.Method;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class CommunicationControllerTest {
  private static final UUID TENANT=UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID USER=UUID.fromString("10000000-0000-0000-0000-000000000001");
  private static final UUID CONVERSATION=UUID.fromString("20000000-0000-0000-0000-000000000001");
  private JdbcTemplate db;private CommunicationController controller;private Authentication auth;
  @BeforeEach void setUp(){TenantContextHolder.set(TENANT);db=mock(JdbcTemplate.class);controller=new CommunicationController(db);auth=mock(Authentication.class);when(auth.getName()).thenReturn(USER.toString());}
  @AfterEach void clear(){TenantContextHolder.clear();}
  @Test void directConversationCannotContainMoreThanTwoParticipants(){
    List<UUID> others=List.of(UUID.randomUUID(),UUID.randomUUID());
    assertThrows(IllegalArgumentException.class,()->controller.create(new CommunicationController.CreateConversation("DIRECT",null,others),auth));
    verify(db,never()).queryForObject(anyString(),eq(Integer.class),any(Object[].class));
    verify(db,never()).update(anyString(),any(Object[].class));
  }
  @Test void rejectsOversizedConversationTitleAndParticipantListBeforeWrites(){assertThrows(IllegalArgumentException.class,()->controller.create(new CommunicationController.CreateConversation("GROUP","T".repeat(201),List.of(USER)),auth));List<UUID> tooMany=new ArrayList<>();for(int i=0;i<101;i++)tooMany.add(UUID.randomUUID());assertThrows(IllegalArgumentException.class,()->controller.create(new CommunicationController.CreateConversation("GROUP",null,tooMany),auth));verify(db,never()).update(anyString(),any(Object[].class));}
  @Test void rejectsOversizedMessageBeforeInsert(){when(db.queryForObject(anyString(),eq(Integer.class),any(Object[].class))).thenReturn(1);assertThrows(IllegalArgumentException.class,()->controller.send(CONVERSATION,new CommunicationController.SendMessage("M".repeat(10001)),auth));verify(db,never()).update(contains("insert into messages"),any(Object[].class));}
  @Test void createSendAndReadAreTransactional(){for(String name:List.of("create","send","read")){Method method=Arrays.stream(CommunicationController.class.getMethods()).filter(m->m.getName().equals(name)).findFirst().orElseThrow();assertTrue(method.isAnnotationPresent(Transactional.class),name+" must be transactional");}}
}
