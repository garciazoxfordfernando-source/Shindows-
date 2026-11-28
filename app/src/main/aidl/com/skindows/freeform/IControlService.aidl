package com.skindows.freeform;

import com.skindows.freeform.bean.FreeformTaskInfo;

interface IControlService {
    boolean init();
    boolean execShell(String command);
    String execShellWithOutput(String command);
    List<FreeformTaskInfo> getFreeformTasks();
    FreeformTaskInfo findFreeformTask(String packageName, int userId);
    boolean moveOrResizeFreeformTask(int taskId, int left, int top, int right, int bottom);
    int minimizeFreeformTask(int taskId);
    boolean restoreTaskToFreeform(int taskId, int left, int top, int right, int bottom, boolean useBounds);
    String getCapabilitiesSummary();
}
