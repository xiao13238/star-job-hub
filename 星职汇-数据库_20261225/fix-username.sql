SET NAMES utf8mb4;
USE xingzhihui;
UPDATE sys_user SET real_name = '李同学' WHERE username = 'stu1';
SELECT id, username, real_name, role FROM sys_user WHERE deleted = 0;
