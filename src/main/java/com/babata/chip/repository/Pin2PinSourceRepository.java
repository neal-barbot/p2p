package com.babata.chip.repository;

import com.babata.chip.repository.mapper.Pin2PinSourceCustomMapper;
import com.babata.chip.repository.model.Pin2PinSourceRecord;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public class Pin2PinSourceRepository {
    private final Pin2PinSourceCustomMapper mapper;

    public Pin2PinSourceRepository(Pin2PinSourceCustomMapper mapper) {
        this.mapper = mapper;
    }

    public void insert(Pin2PinSourceRecord source) {
        mapper.insert(source);
    }

    public List<Pin2PinSourceRecord> listAuthorized(String workspaceId, Integer userId) {
        return mapper.selectByWorkspaceAndUser(workspaceId, Long.valueOf(userId));
    }

    public Pin2PinSourceRecord getAuthorized(String sourceId, String workspaceId, Integer userId) {
        return mapper.selectAuthorized(sourceId, workspaceId, Long.valueOf(userId));
    }

    public void updateParseState(Pin2PinSourceRecord source) {
        mapper.updateParseState(source);
    }

    public boolean deleteAuthorized(String sourceId, String workspaceId, Integer userId) {
        return mapper.deleteAuthorized(sourceId, workspaceId, Long.valueOf(userId)) > 0;
    }
}
