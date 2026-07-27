package com.babata.chip.repository;

import com.babata.chip.common.enums.StatusEnum;
import com.babata.chip.repository.entity.ChipCompareRecordDO;
import com.babata.chip.repository.entity.ChipCompareRecordDOExample;
import com.babata.chip.repository.mapper.ChipCompareRecordMapper;
import jakarta.annotation.Resource;
import org.apache.commons.collections.CollectionUtils;
import org.apache.ibatis.session.RowBounds;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.List;

@Repository
public class ChipCompareRecordRepository {
    @Resource
    private ChipCompareRecordMapper chipCompareRecordMapper;

    public void addRecord(ChipCompareRecordDO recordDO) {
        chipCompareRecordMapper.insert(recordDO);
    }

    public List<ChipCompareRecordDO> getRecords(Integer userId) {
        if (userId == null) {
            return new ArrayList<>();
        }
        ChipCompareRecordDOExample example = new ChipCompareRecordDOExample();
        example.createCriteria().andUserIdEqualTo(userId);
        example.setOrderByClause("id desc");
        List<ChipCompareRecordDO> res = chipCompareRecordMapper.selectByExample(example);
        if (CollectionUtils.isEmpty(res)) {
            return new ArrayList<>();
        }
        return res;
    }

    public List<ChipCompareRecordDO> getAllRecordsWithPagination(Integer pageNum, Integer pageSize) {
        // 使用MyBatis的RowBounds实现分页
        int offset = (pageNum - 1) * pageSize;
        RowBounds rowBounds = new RowBounds(offset, pageSize);

        ChipCompareRecordDOExample example = new ChipCompareRecordDOExample();
        example.setOrderByClause("id desc");

        List<ChipCompareRecordDO> res = chipCompareRecordMapper.selectBasicFieldsByExample(example, rowBounds);

        if (CollectionUtils.isEmpty(res)) {
            return new ArrayList<>();
        }

        // 清空result字段，避免传输大量数据
        res.forEach(record -> record.setResult(null));
        return res;
    }

    public long getAllRecordCount() {
        ChipCompareRecordDOExample example = new ChipCompareRecordDOExample();
        return chipCompareRecordMapper.countByExample(example);
    }

    public long getRecordCountByUserId(Integer userId) {
        if (userId == null) {
            return 0;
        }
        ChipCompareRecordDOExample example = new ChipCompareRecordDOExample();
        example.createCriteria().andUserIdEqualTo(userId);
        return chipCompareRecordMapper.countByExample(example);
    }


    public List<ChipCompareRecordDO> getRecordsWithPagination(Integer userId, Integer pageNum, Integer pageSize) {
        if (userId == null) {
            return new ArrayList<>();
        }

        // 使用MyBatis的RowBounds实现分页
        int offset = (pageNum - 1) * pageSize;
        RowBounds rowBounds = new RowBounds(offset, pageSize);

        ChipCompareRecordDOExample example = new ChipCompareRecordDOExample();
        example.createCriteria().andUserIdEqualTo(userId);
        example.setOrderByClause("id desc");

        // 注意：这里仍然会查询所有字段，需要进一步优化
        // <!-- 在ChipCompareRecordMapper.xml中添加 -->
        //<select id="selectBasicFieldsByExample" parameterType="com.babata.chip.repository.entity.ChipCompareRecordDOExample" resultMap="BaseResultMap">
        //  SELECT id, user_id, first_chip_part_number, second_chip_part_number, file_list, status, model,
        //         input_tokens, output_tokens, duration, cost, create_time, modify_time
        //  FROM chip_compare_record
        //  <if test="_parameter != null">
        //    <include refid="Example_Where_Clause" />
        //  </if>
        //  <if test="_parameter != null and _parameter.orderByClause != null">
        //    ORDER BY ${orderByClause}
        //  </if>
        //</select>
        List<ChipCompareRecordDO> res = chipCompareRecordMapper.selectBasicFieldsByExample(example, rowBounds);

        if (CollectionUtils.isEmpty(res)) {
            return new ArrayList<>();
        }

        // 清空result字段，避免传输大量数据
        res.forEach(record -> record.setResult(null));
        return res;
    }

    public ChipCompareRecordDO getRecordById(Integer recordId) {
        if (recordId == null) {
            return null;
        }
        ChipCompareRecordDOExample example = new ChipCompareRecordDOExample();
        example.createCriteria().andIdEqualTo(recordId);
        List<ChipCompareRecordDO> res = chipCompareRecordMapper.selectByExample(example);
        if (CollectionUtils.isEmpty(res)) {
            return null;
        }
        return res.get(0);
    }

    public long getValidRecordCountByUserId(Integer userId) {
        ChipCompareRecordDOExample example = new ChipCompareRecordDOExample();
        example.createCriteria()
                .andUserIdEqualTo(userId)
                .andStatusEqualTo(StatusEnum.VALID.getCode());
        return chipCompareRecordMapper.countByExample(example);
    }

    public ChipCompareRecordDO getLastRecordByUserId(Integer userId) {
        ChipCompareRecordDOExample example = new ChipCompareRecordDOExample();
        example.createCriteria()
                .andUserIdEqualTo(userId);
        example.setOrderByClause("id desc");
        List<ChipCompareRecordDO> res = chipCompareRecordMapper.selectByExample(example);
        if (CollectionUtils.isEmpty(res)) {
            return null;
        }
        return res.get(0);
    }

    public ChipCompareRecordDO getLatestSuccessRecordByCacheKey(String cacheKey) {
        if (cacheKey == null || cacheKey.isBlank()) {
            return null;
        }
        return chipCompareRecordMapper.selectLatestSuccessByCacheKey(cacheKey);
    }
}
