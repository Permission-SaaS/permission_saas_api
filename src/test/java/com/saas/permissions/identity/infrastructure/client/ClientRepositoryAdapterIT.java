package com.saas.permissions.identity.infrastructure.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;

import com.saas.permissions.TestcontainersConfiguration;
import com.saas.permissions.identity.domain.client.AuthProvider;
import com.saas.permissions.identity.domain.client.Client;
import com.saas.permissions.identity.domain.client.ClientRepository;

@SpringBootTest
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
@DisplayName("ClientRepositoryAdapter (IT)")
class ClientRepositoryAdapterIT {

    @Autowired
    private ClientRepository clientRepository;

    private static String uniqueEmail() {
        return "client-" + UUID.randomUUID() + "@email.com";
    }

    private Client newClient(String email) {
        return Client.builder()
                .name("Maria")
                .email(email)
                .provider(AuthProvider.local)
                .build();
    }

    @Test
    @DisplayName("should save a client and find it by email")
    void shouldSaveAndFindByEmail() {
        String email = uniqueEmail();
        clientRepository.save(newClient(email));

        var found = clientRepository.findByEmail(email);

        assertThat(found).isPresent();
        assertThat(found).hasValueSatisfying(savedClient -> {
            assertThat(savedClient.getId()).isNotNull();
            assertThat(savedClient.getName()).isEqualTo("Maria");
            assertThat(savedClient.getEmail()).isEqualTo(email);
            assertThat(savedClient.getProvider()).isEqualTo(AuthProvider.local);
            assertThat(savedClient.getCreatedAt()).isNotNull();
        });
    }

    @Test
    @DisplayName("should keep createdAt and deletedAt when an existing client is saved again")
    void shouldKeepTheTimestampsOnUpdate() {
        Client client = clientRepository.save(newClient(uniqueEmail()));
        // Read back from the database, which keeps microseconds; the value in memory still has nanoseconds.
        OffsetDateTime createdAt = clientRepository.findById(client.getId()).orElseThrow().getCreatedAt();
        OffsetDateTime deletedAt = OffsetDateTime.now().truncatedTo(ChronoUnit.MICROS);

        client.setDeletedAt(deletedAt);
        clientRepository.save(client);
        client.setLoginAttempts(1);
        Client updated = clientRepository.save(client);

        Client reloaded = clientRepository.findById(client.getId()).orElseThrow();
        assertThat(updated.getCreatedAt()).isNotNull();
        assertThat(reloaded.getCreatedAt()).isEqualTo(createdAt);
        assertThat(reloaded.getDeletedAt()).isEqualTo(deletedAt);
        assertThat(reloaded.getLoginAttempts()).isEqualTo(1);
    }

    @Test
    @DisplayName("should refuse a second client whose e-mail differs only by case")
    void shouldRefuseTheSameEmailInAnotherCase() {
        String email = uniqueEmail();
        clientRepository.save(newClient(email));

        assertThatThrownBy(() -> clientRepository.save(newClient(email.toUpperCase())))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
