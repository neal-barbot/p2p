package com.babata.chip.repository;

import com.babata.chip.repository.entity.Pin2PinHandoffDO;
import com.babata.chip.repository.mapper.Pin2PinHandoffMapper;
import org.springframework.stereotype.Repository;

import java.util.Date;

@Repository
public class Pin2PinHandoffRepository {
    private final Pin2PinHandoffMapper mapper;

    public Pin2PinHandoffRepository(Pin2PinHandoffMapper mapper) {
        this.mapper = mapper;
    }

    public Pin2PinHandoffDO create(Pin2PinHandoffDO record) {
        int inserted = mapper.insert(record);
        if (inserted != 1) {
            throw new IllegalStateException(
                    "Expected one Pin2Pin handoff row to be inserted, but inserted " + inserted);
        }
        return record;
    }

    public Pin2PinHandoffDO consume(String codeHash, Date now) {
        if (mapper.consume(codeHash, now) != 1) {
            return null;
        }
        return mapper.selectByCodeHash(codeHash);
    }
}
