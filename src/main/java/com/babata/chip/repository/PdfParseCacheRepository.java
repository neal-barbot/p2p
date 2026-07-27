package com.babata.chip.repository;

import com.babata.chip.repository.entity.PdfParseCacheDO;
import com.babata.chip.repository.mapper.PdfParseCacheMapper;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Repository;

@Repository
public class PdfParseCacheRepository {
    @Resource
    private PdfParseCacheMapper pdfParseCacheMapper;

    public PdfParseCacheDO getByFileMd5(String fileMd5) {
        return pdfParseCacheMapper.selectByFileMd5(fileMd5);
    }

    public void upsert(PdfParseCacheDO cacheDO) {
        PdfParseCacheDO exist = getByFileMd5(cacheDO.getFileMd5());
        if (exist == null) {
            pdfParseCacheMapper.insert(cacheDO);
            return;
        }
        pdfParseCacheMapper.updateByFileMd5(cacheDO);
    }
}
