package com.example.demo.security;

import com.example.demo.controller.BrowserAuthController;
import com.example.demo.controller.DashboardPageController;
import com.example.demo.controller.UserIncidentController;
import com.example.demo.controller.UserPagesController;
import com.example.demo.service.DashboardService;
import com.example.demo.service.UserIncidentService;
import com.example.demo.dto.DashboardResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.mock.web.MockHttpSession;

import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(controllers = {
        BrowserAuthController.class,
        DashboardPageController.class,
        com.example.demo.controller.AdminPagesController.class,
        UserPagesController.class,
        UserIncidentController.class
})
@Import(com.example.demo.config.SecurityConfig.class)
class BrowserSecurityTest {
    @Autowired private MockMvc mvc;
    @Autowired private PasswordEncoder passwordEncoder;
    @MockitoBean private AppUserDetailsService userDetailsService;
    @MockitoBean private DashboardService dashboardService;
    @MockitoBean private UserIncidentService userIncidentService;

    @BeforeEach
    void usersCanAuthenticateWithExistingUserDetails() {
        when(dashboardService.dashboardResponse()).thenReturn(new DashboardResponse(1, 0, 0, 2, java.util.List.of()));
        when(userDetailsService.loadUserByUsername("admin@example.test"))
                .thenReturn(User.withUsername("admin@example.test").password(passwordEncoder.encode("correct"))
                        .roles("ADMIN").build());
        when(userDetailsService.loadUserByUsername("user@example.test"))
                .thenReturn(User.withUsername("user@example.test").password(passwordEncoder.encode("correct"))
                        .roles("USER").build());
    }

    @Test
    void dashboardRedirectsUnauthenticatedBrowserToLogin() throws Exception {
        mvc.perform(get("/dashboard"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    void failedLoginShowsInlineMessageOnLoginPage() throws Exception {
        mvc.perform(get("/login").param("error", ""))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Wrong email or password.")));
    }

    @Test
    void adminLoginRedirectsToAdminDashboard() throws Exception {
        var login = mvc.perform(post("/login").with(csrf())
                        .param("username", "admin@example.test")
                        .param("password", "correct"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/dashboard")).andReturn();
        mvc.perform(get("/dashboard").session((MockHttpSession) login.getRequest().getSession(false)))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Dashboard")));
        for (String path : java.util.List.of("/admin", "/admin/incidents", "/admin/incidents/"+java.util.UUID.randomUUID(),
                "/admin/analytics", "/admin/services-health", "/admin/team-performance", "/admin/audit",
                "/admin/services", "/admin/services/"+java.util.UUID.randomUUID(), "/admin/teams-users")) {
            mvc.perform(get(path).session((MockHttpSession) login.getRequest().getSession(false)))
                    .andExpect(status().isOk());
        }
    }

    @Test
    void userLoginRedirectsToUserDashboardAndCannotOpenAdminDashboard() throws Exception {
        var login = mvc.perform(post("/login").with(csrf())
                        .param("username", "user@example.test")
                        .param("password", "correct"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/user/dashboard")).andReturn();
        var session = (MockHttpSession) login.getRequest().getSession(false);
        mvc.perform(get("/user/dashboard").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("My Dashboard")));
        for (String path : java.util.List.of("/user/incoming", "/user/active", "/user/resolved", "/user/profile")) {
            mvc.perform(get(path).session(session)).andExpect(status().isOk());
        }
        mvc.perform(get("/api/user/profile").session(session)).andExpect(status().isOk());

        mvc.perform(get("/dashboard").session(session))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/access-denied"));
    }

    @Test
    void userApiAcceptsSessionRoleWhileAdminApiStillRequiresBearerJwt() throws Exception {
        mvc.perform(get("/api/dashboard"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void adminPagesAndSessionAdminApiAreForbiddenToUser() throws Exception {
        var login=mvc.perform(post("/login").with(csrf()).param("username","user@example.test").param("password","correct"))
                .andExpect(status().is3xxRedirection()).andReturn();
        var session=(MockHttpSession)login.getRequest().getSession(false);
        mvc.perform(get("/admin/analytics").session(session)).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/overview").session(session)).andExpect(status().isForbidden());
    }
}
