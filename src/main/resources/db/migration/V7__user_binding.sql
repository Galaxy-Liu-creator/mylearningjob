-- 账号绑定：手机号 + 邮箱/手机验证标记。
-- 存量邮箱（老表单填写）保持 email_verified=0，界面显示"未验证"并引导重新验证。
-- 不加唯一索引：存量数据可能存在重复邮箱，唯一性由绑定时服务层校验（冲突返回 40900）。
ALTER TABLE `user`
  ADD COLUMN `phone` varchar(20) DEFAULT NULL,
  ADD COLUMN `email_verified` tinyint(1) NOT NULL DEFAULT 0,
  ADD COLUMN `phone_verified` tinyint(1) NOT NULL DEFAULT 0;
