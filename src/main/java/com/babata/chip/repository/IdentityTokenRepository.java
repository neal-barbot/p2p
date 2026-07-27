package com.babata.chip.repository;

import com.babata.chip.repository.entity.IdentityTokenDO;
import com.babata.chip.repository.mapper.IdentityTokenMapper;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Repository;

@Repository
public class IdentityTokenRepository {

    @Resource
    private IdentityTokenMapper tokenMapper;

    public void add(IdentityTokenDO tokenDO) {
        tokenMapper.insert(tokenDO);
    }

    public IdentityTokenDO getByToken(String token) {
        return tokenMapper.selectByToken(token);
    }
}
