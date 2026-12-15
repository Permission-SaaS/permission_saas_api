package com.saas.permissions.identity.infrastructure.client;

import static org.assertj.core.api.Assertions.assertThat;

import com.saas.permissions.TestcontainersConfiguration;
import com.saas.permissions.identity.domain.client.AuthProvider;
import com.saas.permissions.identity.domain.client.Client;
import com.saas.permissions.identity.domain.client.ClientRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
@DisplayName("ClientRepositoryAdapter (IT)")
class ClientRepositoryAdapterIT {

    @Autowired
    private ClientRepository clientRepository;

    @Test
    @DisplayName("should save a client and find it by email")
    void shouldSaveAndFindByEmail() {
        var client = Client.builder()
                .name("Maria")
                .email("maria@email.com")
                .provider(AuthProvider.local)
                .build();

        clientRepository.save(client);

        var found = clientRepository.findByEmail("maria@email.com");

        assertThat(found).isPresent();
        assertThat(found).hasValueSatisfying(savedClient -> {
            assertThat(savedClient.getId()).isNotNull();
            assertThat(savedClient.getName()).isEqualTo("Maria");
            assertThat(savedClient.getEmail()).isEqualTo("maria@email.com");
            assertThat(savedClient.getProvider()).isEqualTo(AuthProvider.local);
        });
    }
}