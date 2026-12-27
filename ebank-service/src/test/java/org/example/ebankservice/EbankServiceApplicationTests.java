package org.example.ebankservice;

import java.util.List;
import java.util.Map;
import org.example.ebankservice.Model.Customer;
import org.example.ebankservice.Repository.bankAccountRepository;
import org.example.ebankservice.feign.CustomerRestClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.is;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "eureka.client.enabled=false")
@AutoConfigureMockMvc
class EbankServiceApplicationTests {
    @Autowired MockMvc mvc;
    @Autowired bankAccountRepository repository;
    @MockitoBean JwtDecoder decoder;
    @MockitoBean CustomerRestClient customers;

    @BeforeEach
    void setup() {
        token("client-demo", "CLIENT");
        token("client-two", "CLIENT");
        token("unmapped", "CLIENT");
        token("advisor-demo", "ADVISOR");
        var john = new Customer();
        john.setId(1L);
        john.setName("John");
        when(customers.getCustomerById(1L)).thenReturn(john);
    }

    private void token(String login, String role) {
        when(decoder.decode(login)).thenReturn(Jwt.withTokenValue(login)
                .header("alg", "RS256").subject("subject-" + login)
                .claim("preferred_username", login)
                .claim("realm_access", Map.of("roles", List.of(role))).build());
    }

    @Test
    void onlyAdvisorsCanReadTheDirectory() throws Exception {
        mvc.perform(get("/accounts")).andExpect(status().isUnauthorized());
        mvc.perform(get("/accounts/mine")).andExpect(status().isUnauthorized());
        mvc.perform(get("/accounts").header("Authorization", "Bearer client-demo")).andExpect(status().isForbidden());
        mvc.perform(get("/accounts/customer/2").header("Authorization", "Bearer client-demo")).andExpect(status().isForbidden());
        mvc.perform(post("/accounts").header("Authorization", "Bearer client-demo")).andExpect(status().isForbidden());
        mvc.perform(post("/mcp").header("Authorization", "Bearer client-demo")).andExpect(status().isForbidden());
        mvc.perform(get("/accounts").header("Authorization", "Bearer advisor-demo"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(9));
        mvc.perform(get("/accounts/customer/1").header("Authorization", "Bearer advisor-demo"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(3));
    }

    @Test
    void clientScopeComesFromTheTokenAndAppliesToIndividualAccounts() throws Exception {
        mvc.perform(get("/accounts/mine?customerId=2").header("Authorization", "Bearer client-demo"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[*].customerId", everyItem(is(1))))
                .andExpect(jsonPath("$[0].customer.name").value("John"));
        mvc.perform(get("/accounts/mine").header("Authorization", "Bearer client-two"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[*].customerId", everyItem(is(2))));
        mvc.perform(get("/accounts/mine").header("Authorization", "Bearer unmapped"))
                .andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
        String id = repository.findAllByCustomerId(1L).get(0).getId();
        mvc.perform(get("/accounts/" + id).header("Authorization", "Bearer client-demo")).andExpect(status().isOk());
        mvc.perform(get("/accounts/" + id).header("Authorization", "Bearer client-two")).andExpect(status().isNotFound());
    }
}
