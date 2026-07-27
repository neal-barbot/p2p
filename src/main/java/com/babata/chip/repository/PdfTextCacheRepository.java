package com.babata.chip.repository;

import com.babata.chip.repository.entity.PdfTextCacheDO;
import com.babata.chip.repository.mapper.PdfTextCacheMapper;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Repository;

@Repository
public class PdfTextCacheRepository {
    @Resource
    private PdfTextCacheMapper pdfTextCacheMapper;

    public PdfTextCacheDO getByFileMd5(String fileMd5) {
        return pdfTextCacheMapper.selectByFileMd5(fileMd5);
    }

    public PdfTextCacheDO getLatestByFileName(String fileName) {
        return pdfTextCacheMapper.selectLatestByFileName(fileName);
    }

    public void upsert(PdfTextCacheDO cacheDO) {
        PdfTextCacheDO exist = getByFileMd5(cacheDO.getFileMd5());
        if (exist == null) {
            pdfTextCacheMapper.insert(cacheDO);
            return;
        }
        pdfTextCacheMapper.updateByFileMd5(cacheDO);
    }
}
