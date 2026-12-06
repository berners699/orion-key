package com.orionkey;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.orionkey.entity.PaymentChannel;
import com.orionkey.exception.BusinessException;
import com.orionkey.repository.PaymentChannelRepository;
import com.orionkey.service.impl.AdminPaymentChannelServiceImpl;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AdminPaymentChannelConfigurationTests {
    private final PaymentChannelRepository repository = mock(PaymentChannelRepository.class);
    private final ObjectMapper json = new ObjectMapper();
    private final AdminPaymentChannelServiceImpl service = new AdminPaymentChannelServiceImpl(repository, json);

    @Test
    void enabledBepusdtRequiresARealServiceUrlAndCallback() {
        Map<String, Object> request = Map.of(
                "provider_type", "usdt", "channel_code", "usdt_trc20", "channel_name", "USDT",
                "config_data", Map.of("api_token", "test-only-token", "notify_url", "https://shop.example/api/payments/webhook/usdt"));
        assertThatThrownBy(() -> service.createChannel(request))
                .isInstanceOf(BusinessException.class).hasMessageContaining("api_url");

        Map<String, Object> invalidUrl = Map.of(
                "provider_type", "usdt", "channel_code", "usdt_trc20", "channel_name", "USDT",
                "config_data", Map.of("api_url", "bepusdt", "api_token", "test-only-token", "notify_url", "https://shop.example/api/payments/webhook/usdt"));
        assertThatThrownBy(() -> service.createChannel(invalidUrl))
                .isInstanceOf(BusinessException.class).hasMessageContaining("api_url");
    }

    @Test
    void editingAddressPreservesTheStoredTokenWhenItsMaskedValueIsSubmitted() throws Exception {
        var channel = new PaymentChannel();
        channel.setProviderType("usdt");
        channel.setConfigData(json.writeValueAsString(Map.of("api_token", "fixture-only-token")));
        UUID id = UUID.randomUUID();
        when(repository.findById(id)).thenReturn(Optional.of(channel));

        service.updateChannel(id, Map.of("config_data", Map.of(
                "api_url", "http://bepusdt:8080", "api_token", "fixt****en",
                "notify_url", "https://shop.example/api/payments/webhook/usdt")));

        assertThat(json.readTree(channel.getConfigData()).get("api_token").asText()).isEqualTo("fixture-only-token");
        verify(repository).save(channel);
    }

    @Test
    void anIncompleteChannelMayBeDisabled() {
        var channel = new PaymentChannel();
        channel.setProviderType("usdt");
        UUID id = UUID.randomUUID();
        when(repository.findById(id)).thenReturn(Optional.of(channel));
        service.updateChannel(id, Map.of("is_enabled", false));
        assertThat(channel.isEnabled()).isFalse();
    }
}
