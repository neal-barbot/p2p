package com.babata.chip.repository;

import com.babata.chip.repository.entity.Pin2PinHandoffDO;
import com.babata.chip.repository.mapper.Pin2PinHandoffMapper;
import org.junit.jupiter.api.Test;

import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class Pin2PinHandoffRepositoryTest {

    @Test
    void consumeReturnsRecordOnlyWhenConditionalUpdateClaimsCode() {
        Pin2PinHandoffMapper mapper = mock(Pin2PinHandoffMapper.class);
        Pin2PinHandoffDO expected = new Pin2PinHandoffDO();
        Date now = new Date();
        when(mapper.consume("hash", now)).thenReturn(1);
        when(mapper.selectByCodeHash("hash")).thenReturn(expected);

        Pin2PinHandoffRepository repository = new Pin2PinHandoffRepository(mapper);

        assertThat(repository.consume("hash", now)).isSameAs(expected);
        verify(mapper).consume("hash", now);
        verify(mapper).selectByCodeHash("hash");
    }

    @Test
    void consumeDoesNotReadRecordWhenCodeWasNotClaimed() {
        Pin2PinHandoffMapper mapper = mock(Pin2PinHandoffMapper.class);
        Date now = new Date();
        when(mapper.consume("hash", now)).thenReturn(0);

        Pin2PinHandoffRepository repository = new Pin2PinHandoffRepository(mapper);

        assertThat(repository.consume("hash", now)).isNull();
        verify(mapper).consume("hash", now);
        verify(mapper, never()).selectByCodeHash(any());
    }

    @Test
    void createDelegatesToMapper() {
        Pin2PinHandoffMapper mapper = mock(Pin2PinHandoffMapper.class);
        Pin2PinHandoffDO handoff = new Pin2PinHandoffDO();
        when(mapper.insert(handoff)).thenReturn(1);
        Pin2PinHandoffRepository repository = new Pin2PinHandoffRepository(mapper);

        assertThat(repository.create(handoff)).isSameAs(handoff);

        verify(mapper).insert(eq(handoff));
    }

    @Test
    void createRejectsUnexpectedInsertCount() {
        Pin2PinHandoffMapper mapper = mock(Pin2PinHandoffMapper.class);
        Pin2PinHandoffDO handoff = new Pin2PinHandoffDO();
        when(mapper.insert(handoff)).thenReturn(0);
        Pin2PinHandoffRepository repository = new Pin2PinHandoffRepository(mapper);

        assertThatIllegalStateException()
                .isThrownBy(() -> repository.create(handoff))
                .withMessage("Expected one Pin2Pin handoff row to be inserted, but inserted 0");
    }

    @Test
    void createRejectsMultipleInsertedRows() {
        Pin2PinHandoffMapper mapper = mock(Pin2PinHandoffMapper.class);
        Pin2PinHandoffDO handoff = new Pin2PinHandoffDO();
        when(mapper.insert(handoff)).thenReturn(2);
        Pin2PinHandoffRepository repository = new Pin2PinHandoffRepository(mapper);

        assertThatIllegalStateException()
                .isThrownBy(() -> repository.create(handoff))
                .withMessage("Expected one Pin2Pin handoff row to be inserted, but inserted 2");
    }
}
