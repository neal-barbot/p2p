package com.babata.chip.service;

import com.babata.chip.common.enums.BalanceChangeTypeEnum;
import com.babata.chip.common.enums.OrderStatusEnum;
import com.babata.chip.repository.BalanceChangeLogRepository;
import com.babata.chip.repository.PaymentOrderRepository;
import com.babata.chip.repository.UserBalanceRepository;
import com.babata.chip.repository.entity.BalanceChangeLogDO;
import com.babata.chip.repository.entity.PaymentOrderDO;
import com.babata.chip.repository.entity.UserBalanceDO;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Date;
import java.util.UUID;

@Service
@Slf4j
public class UserBalanceService {

    @Resource
    private UserBalanceRepository userBalanceRepository;

    @Resource
    private BalanceChangeLogRepository balanceChangeLogRepository;

    @Resource
    private PaymentOrderRepository paymentOrderRepository;

    @Transactional(rollbackFor = Exception.class)
    public void rechargeBalance(Integer userId, BigDecimal amount, String orderId) {
        UserBalanceDO balance = this.getUserBalance(userId);

        // 记录变动前余额
        BigDecimal beforeBalance = balance.getTotalBalance();

        // 更新余额
        BigDecimal afterBalance = beforeBalance.add(amount);
        balance.setTotalBalance(afterBalance);
        balance.setModifyTime(new Date());
        userBalanceRepository.update(balance);

        // 记录充值流水
        BalanceChangeLogDO balanceChangeLogDO = new BalanceChangeLogDO();
        balanceChangeLogDO.setUserId(userId);
        balanceChangeLogDO.setChangeNum(amount);
        balanceChangeLogDO.setType(BalanceChangeTypeEnum.RECHARGE.getCode());
        balanceChangeLogDO.setOrderId(orderId);
        balanceChangeLogDO.setRemark("支付宝充值");
        balanceChangeLogDO.setBeforeBalance(beforeBalance);
        balanceChangeLogDO.setAfterBalance(afterBalance);
        balanceChangeLogDO.setCreateTime(new Date());
        balanceChangeLogDO.setModifyTime(new Date());
        int res = balanceChangeLogRepository.save(balanceChangeLogDO);
        if (res <= 0) {
            log.error("save balanceChangeLog failed");
            throw new RuntimeException("save balanceChangeLog failed");
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public boolean consumeBalance(Integer userId, String orderId, BigDecimal amount) {
        if (orderId == null) {
            orderId = "CHIP_COMPARE_CONSUME_" + System.currentTimeMillis() + "_" + UUID.randomUUID().toString().substring(0, 8);
        }
        // 生成订单记录
        PaymentOrderDO order = new PaymentOrderDO();
        order.setOrderId(orderId);
        order.setUserId(userId);
        order.setAmount(amount.negate());
        order.setStatus(OrderStatusEnum.CONSUMED.getCode());
        order.setProductName("芯片对比调用");
        order.setCreateTime(new Date());
        order.setModifyTime(new Date());

        if (paymentOrderRepository.save(order) <= 0) {
            log.error("consumeBalance, save order failed: orderId={}", orderId);
            throw new RuntimeException("save order error");
        }

        // 查询扣减前余额
        UserBalanceDO balance = userBalanceRepository.findByUserId(userId);
        if (balance == null || balance.getTotalBalance().compareTo(amount) < 0) {
            log.warn("consumeBalance insufficient balance: userId={}, balance={}, amount={}",
                    userId, balance != null ? balance.getTotalBalance() : null, amount);
            throw new RuntimeException("insufficient balance");
        }

        BigDecimal beforeBalance = balance.getTotalBalance();
        BigDecimal afterBalance = beforeBalance.subtract(amount);

        // 原子扣减
        int updated = userBalanceRepository.consumeBalance(userId, amount);
        if (updated <= 0) {
            log.error("consumeBalance update failed: userId={}, amount={}", userId, amount);
            throw new RuntimeException("update balance error");
        }

        // 记录消费流水
        BalanceChangeLogDO balanceChangeLogDO = new BalanceChangeLogDO();
        balanceChangeLogDO.setUserId(userId);
        balanceChangeLogDO.setChangeNum(amount.negate());
        balanceChangeLogDO.setType(BalanceChangeTypeEnum.CONSUME.getCode());
        balanceChangeLogDO.setOrderId(orderId);
        balanceChangeLogDO.setRemark("芯片对比调用扣减");
        balanceChangeLogDO.setBeforeBalance(beforeBalance); // 扣减前的余额
        balanceChangeLogDO.setAfterBalance(afterBalance);  // 扣减后的余额
        balanceChangeLogDO.setCreateTime(new Date());
        balanceChangeLogDO.setModifyTime(new Date());

        int res = balanceChangeLogRepository.save(balanceChangeLogDO);
        if (res <= 0) {
            log.error("save balanceChangeLog failed: userId={}, orderId={}", userId, orderId);
            throw new RuntimeException("save balanceChangeLog error");
        }

        return true;
    }

    public UserBalanceDO getUserBalance(Integer userId) {
        UserBalanceDO balance = userBalanceRepository.findByUserId(userId);
        if (balance == null) {
            // 初始化用户余额
            balance = new UserBalanceDO();
            balance.setUserId(userId);
            balance.setTotalBalance(BigDecimal.valueOf(0.0));
            balance.setTotalCnt(0);
            balance.setChargeType((byte) 0);
            balance.setCreateTime(new Date());
            balance.setModifyTime(new Date());
            userBalanceRepository.save(balance);
        }
        return balance;
    }
}
