package com.yugahashimoto.andcode.feature.androidcontrol.agentdisplay;

import android.os.Bundle;
import android.os.ParcelFileDescriptor;

interface IDisplayService {
    Bundle perform(String operation, String argument, int x, int y, int z, long timeoutSeconds) = 1;
    Bundle runTool(String operation, String argument, long count, in @nullable ParcelFileDescriptor stream) = 2;
    void destroy() = 16777114;
}
