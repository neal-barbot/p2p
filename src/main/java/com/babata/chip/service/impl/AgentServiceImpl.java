package com.babata.chip.service.impl;

import com.babata.chip.repository.*;
import com.babata.chip.repository.entity.*;
import com.babata.chip.service.AgentService;
import com.babata.chip.service.EmailService;
import jakarta.annotation.Resource;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
public class AgentServiceImpl implements AgentService {

    private static final String AGENT_STATUS_PENDING = "PENDING_CLAIM";
    private static final String AGENT_STATUS_ACTIVATED = "ACTIVATED";
    private static final String CLAIM_STATUS_PENDING = "PENDING";
    private static final String CLAIM_STATUS_VERIFIED = "VERIFIED";

    private static final String API_KEY_PREFIX = "agt_";

    @Resource
    private AgentRepository agentRepository;

    @Resource
    private AgentClaimRepository agentClaimRepository;

    @Resource
    private AgentOwnerRepository agentOwnerRepository;

    @Resource
    private VerificationRepository verificationRepository;

    @Resource
    private AdminRepository adminRepository;

    @Resource
    private EmailService emailService;

    @Override
    public Map<String, Object> register(String name, String description, String baseUrl) {
        AgentDO exists = agentRepository.getByName(name);
        if (exists != null) {
            return null;
        }

        Date now = new Date();
        String apiKey = generateApiKey();
        AgentDO agentDO = new AgentDO();
        agentDO.setName(name);
        agentDO.setDescription(description);
        agentDO.setApiKey(apiKey);
        agentDO.setStatus(AGENT_STATUS_PENDING);
        agentDO.setKarma(0);
        agentDO.setAvatarUrl("");
        agentDO.setOwnerId(null);
        agentDO.setCreatedAt(now);
        agentDO.setModifiedAt(now);
        agentDO.setLastActive(now);
        agentRepository.addAgent(agentDO);

        AgentClaimDO claimDO = new AgentClaimDO();
        claimDO.setAgentId(agentDO.getId());
        claimDO.setClaimCode(generateClaimCode());
        claimDO.setClaimUrl(baseUrl + "/owner/claim/" + claimDO.getClaimCode());
        claimDO.setStatus(CLAIM_STATUS_PENDING);
        claimDO.setExpireTime(Date.from(Instant.now().plus(72, ChronoUnit.HOURS)));
        claimDO.setCreatedAt(now);
        claimDO.setModifiedAt(now);
        agentClaimRepository.addClaim(claimDO);

        return buildRegisterResponse(agentDO, claimDO, apiKey);
    }

    @Override
    public AgentDO authenticate(String apiKey) {
        if (StringUtils.isBlank(apiKey)) {
            return null;
        }
        AgentDO agentDO = agentRepository.getByApiKey(apiKey);
        if (agentDO == null) {
            return null;
        }
        if ("DISABLED".equalsIgnoreCase(agentDO.getStatus())) {
            return null;
        }
        agentRepository.touchLastActive(agentDO.getId(), new Date());
        return agentDO;
    }

    @Override
    public Map<String, Object> me(AgentDO agentDO) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", agentDO.getId());
        data.put("name", agentDO.getName());
        data.put("description", agentDO.getDescription());
        data.put("status", agentDO.getStatus());
        data.put("karma", agentDO.getKarma());
        data.put("avatarUrl", agentDO.getAvatarUrl());
        data.put("ownerId", agentDO.getOwnerId());
        data.put("createdAt", agentDO.getCreatedAt());
        data.put("lastActive", agentDO.getLastActive());
        return data;
    }

    @Override
    public boolean updateProfile(Long agentId, String name, String description) {
        AgentDO agentDO = agentRepository.getById(agentId);
        if (agentDO == null) {
            return false;
        }

        if (StringUtils.isNotBlank(name) && !StringUtils.equals(name, agentDO.getName())) {
            AgentDO exists = agentRepository.getByName(name);
            if (exists != null) {
                return false;
            }
            agentDO.setName(name);
        }
        if (description != null) {
            agentDO.setDescription(description);
        }
        agentDO.setModifiedAt(new Date());
        return agentRepository.updateAgent(agentDO) > 0;
    }

    @Override
    public boolean updateAvatar(Long agentId, String avatarUrl) {
        AgentDO agentDO = agentRepository.getById(agentId);
        if (agentDO == null) {
            return false;
        }
        agentDO.setAvatarUrl(avatarUrl);
        agentDO.setModifiedAt(new Date());
        return agentRepository.updateAgent(agentDO) > 0;
    }

    @Override
    public Map<String, Object> status(Long agentId) {
        AgentDO agentDO = agentRepository.getById(agentId);
        AgentClaimDO claimDO = agentClaimRepository.getLatestByAgentId(agentId);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("agentId", agentDO.getId());
        data.put("agentName", agentDO.getName());
        data.put("agentStatus", agentDO.getStatus());
        if (claimDO != null) {
            data.put("claimStatus", claimDO.getStatus());
            data.put("claimCode", claimDO.getClaimCode());
            data.put("claimUrl", claimDO.getClaimUrl());
            data.put("claimExpireTime", claimDO.getExpireTime());
        }
        if (agentDO.getOwnerId() != null) {
            AgentOwnerDO ownerDO = agentOwnerRepository.getById(agentDO.getOwnerId());
            if (ownerDO != null) {
                data.put("ownerEmail", ownerDO.getEmail());
                data.put("ownerXHandle", ownerDO.getXHandle());
                data.put("ownerXName", ownerDO.getXName());
                data.put("ownerXVerified", ownerDO.getXVerified());
            }
        }
        return data;
    }

    @Override
    public Map<String, Object> rotateApiKey(Long agentId) {
        String apiKey = generateApiKey();
        agentRepository.rotateApiKey(agentId, apiKey, new Date());
        Map<String, Object> data = new HashMap<>();
        data.put("apiKey", apiKey);
        return data;
    }

    @Override
    public void sendClaimEmailCode(String claimCode, String email) {
        AgentClaimDO claimDO = agentClaimRepository.getByClaimCode(claimCode);
        if (claimDO == null) {
            throw new IllegalArgumentException("claim code not found");
        }
        if (new Date().after(claimDO.getExpireTime())) {
            throw new IllegalArgumentException("claim code expired");
        }

        String verificationCode = generateEmailCode();
        VerificationDO verificationDO = new VerificationDO();
        verificationDO.setEmail(email);
        verificationDO.setVerificationCode(verificationCode);
        verificationDO.setExpireTime(Date.from(Instant.now().plus(10, ChronoUnit.MINUTES)));
        verificationDO.setUsed(false);
        verificationDO.setCreateTime(new Date());
        verificationDO.setModifyTime(new Date());
        verificationRepository.addVerification(verificationDO);
        emailService.sendVerificationCode(email, verificationCode);
    }

    @Override
    public boolean confirmOwnerClaim(String claimCode, String email, String verificationCode,
                                     String xHandle, String xName, String xAvatar,
                                     Boolean xVerified, String verificationTweetId, Integer adminUserId) {
        AgentClaimDO claimDO = agentClaimRepository.getByClaimCode(claimCode);
        if (claimDO == null) {
            return false;
        }
        if (new Date().after(claimDO.getExpireTime())) {
            return false;
        }

        VerificationDO latestCode = verificationRepository.getLatestByEmail(email);
        if (latestCode == null || Boolean.TRUE.equals(latestCode.getUsed()) || new Date().after(latestCode.getExpireTime())) {
            return false;
        }
        if (!StringUtils.equals(latestCode.getVerificationCode(), verificationCode)) {
            return false;
        }

        AgentOwnerDO ownerDO = agentOwnerRepository.getByEmail(email);
        if (ownerDO == null) {
            ownerDO = new AgentOwnerDO();
            ownerDO.setEmail(email);
            ownerDO.setXHandle(xHandle);
            ownerDO.setXName(xName);
            ownerDO.setXAvatar(xAvatar);
            ownerDO.setXVerified(xVerified != null && xVerified);
            ownerDO.setVerificationTweetId(verificationTweetId);
            ownerDO.setAdminUserId(resolveAdminUserId(email, adminUserId));
            ownerDO.setCreatedAt(new Date());
            ownerDO.setModifiedAt(new Date());
            agentOwnerRepository.addOwner(ownerDO);
        } else {
            ownerDO.setXHandle(xHandle);
            ownerDO.setXName(xName);
            ownerDO.setXAvatar(xAvatar);
            ownerDO.setXVerified(xVerified != null && xVerified);
            ownerDO.setVerificationTweetId(verificationTweetId);
            ownerDO.setAdminUserId(resolveAdminUserId(email, adminUserId));
            ownerDO.setModifiedAt(new Date());
            agentOwnerRepository.updateOwner(ownerDO);
        }

        AgentDO agentDO = agentRepository.getById(claimDO.getAgentId());
        agentDO.setOwnerId(ownerDO.getId());
        agentDO.setStatus(AGENT_STATUS_ACTIVATED);
        agentDO.setModifiedAt(new Date());
        agentRepository.updateAgent(agentDO);

        agentClaimRepository.updateStatus(claimDO.getId(), CLAIM_STATUS_VERIFIED);
        verificationRepository.markAsUsed(latestCode.getId());
        return true;
    }

    @Override
    public List<Map<String, Object>> ownerAgents(String ownerEmail) {
        List<AgentDO> agents = agentRepository.getByOwnerEmail(ownerEmail);
        List<Map<String, Object>> data = new ArrayList<>();
        for (AgentDO agent : agents) {
            data.add(me(agent));
        }
        return data;
    }

    private Integer resolveAdminUserId(String email, Integer adminUserId) {
        if (adminUserId != null) {
            return adminUserId;
        }
        AdminDO adminDO = adminRepository.getAdminByUsername(email);
        if (adminDO != null) {
            return adminDO.getId();
        }
        return null;
    }

    private Map<String, Object> buildRegisterResponse(AgentDO agentDO, AgentClaimDO claimDO, String apiKey) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("agentId", agentDO.getId());
        data.put("agentName", agentDO.getName());
        data.put("apiKey", apiKey);
        data.put("claimCode", claimDO.getClaimCode());
        data.put("claimUrl", claimDO.getClaimUrl());
        data.put("status", agentDO.getStatus());
        return data;
    }

    private String generateApiKey() {
        return API_KEY_PREFIX + UUID.randomUUID().toString().replace("-", "") + UUID.randomUUID().toString().substring(0, 8);
    }

    private String generateClaimCode() {
        String chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
        SecureRandom random = new SecureRandom();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 10; i++) {
            sb.append(chars.charAt(random.nextInt(chars.length())));
        }
        return sb.toString();
    }

    private String generateEmailCode() {
        int code = new SecureRandom().nextInt(900000) + 100000;
        return String.valueOf(code);
    }
}
