package com.yugahashimoto.andcode.feature.androidcontrol.agentdisplay;

import android.os.Bundle;

interface IDisplayService {
    Bundle perform(String operation, String argument, int x, int y, int z, long timeoutSeconds) = 1;
    void destroy() = 16777114;
}
