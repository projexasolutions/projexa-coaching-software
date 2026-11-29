package com.projexa.coaching.notifications.controller;

import com.projexa.coaching.common.tenant.TenantContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.core.Authentication;
import java.lang.reflect.Method;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class NotificationControllerTest {
  private static final UUID TENANT=UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID USER1=UUID.fromString("10000000-0000-0000-0000-000000000001");
  private static final UUID USER2=UUID.fromString("10000000-0000-0000-0000-000000000002");
  private JdbcTemplate db;private NotificationController controller;private Authentication auth;
  @BeforeEach void setUp(){TenantContextHolder.set(TENANT);db=mock(JdbcTemplate.class);controller=new NotificationController(db);auth=mock(Authentication.class);when(auth.getName()).thenReturn(USER1.toString());}
  @AfterEach void clear(){TenantContextHolder.clear();}
  @Test void defaultListIncludesReadAndUnreadNotifications(){when(db.queryForObject(anyString(),eq(Integer.class),any(Object[].class))).thenReturn(1);when(db.queryForList(anyString(),any(Object[].class))).thenReturn(List.of());controller.list(false,auth);ArgumentCaptor<Object[]> args=ArgumentCaptor.forClass(Object[].class);verify(db).queryForList(anyString(),args.capture());assertEquals(false,args.getValue()[2]);}
  @Test void unreadOnlyFilterPassesTrue(){when(db.queryForObject(anyString(),eq(Integer.class),any(Object[].class))).thenReturn(1);when(db.queryForList(anyString(),any(Object[].class))).thenReturn(List.of());controller.list(true,auth);ArgumentCaptor<Object[]> args=ArgumentCaptor.forClass(Object[].class);verify(db).queryForList(anyString(),args.capture());assertEquals(true,args.getValue()[2]);}
  @Test void validatesAllBroadcastRecipientsBeforeAnyInsert(){when(db.queryForObject(anyString(),eq(Integer.class),any(Object[].class))).thenReturn(1).thenReturn(0);assertThrows(RuntimeException.class,()->controller.broadcast(new NotificationController.Broadcast(List.of(USER1,USER2),"INFO","Title","Body")));verify(db,never()).update(anyString(),any(Object[].class));}
  @Test void broadcastIsTransactional(){Method method=Arrays.stream(NotificationController.class.getMethods()).filter(m->m.getName().equals("broadcast")).findFirst().orElseThrow();assertTrue(method.isAnnotationPresent(Transactional.class));}
}
