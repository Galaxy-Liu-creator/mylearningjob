-- W0 稳定来源必须一对一；NULL 旧任务可并存并由受控清理归档。
ALTER TABLE `document_import_task`
  ADD UNIQUE INDEX `uk_import_task_stored_file` (`stored_file_id`);