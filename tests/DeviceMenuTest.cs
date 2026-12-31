using System;
using System.Windows.Forms;

// Compile together with desktop/DeviceWindow.cs. No service or device data needed.
static class DeviceMenuTest {
    [STAThread] static void Main(){
        Application.SetUnhandledExceptionMode(UnhandledExceptionMode.ThrowException);
        ContextMenuStrip menu;
        using(var window=new DeviceWindow()){
            menu=window.PrepareDevices();
            menu.Opacity=0;
            int calls=0;
            for(int i=0;i<30;i++){
                if(window.PrepareDevices()!=menu||menu.Items.Count!=0)throw new Exception("stale entries");
                var entry=new ToolStripMenuItem("Test device");
                var action=entry.DropDownItems.Add("Test action",null,(s,e)=>calls++);
                entry.DropDown.Opacity=0;
                menu.Items.Add(entry);
                menu.Show(0,0);
                entry.ShowDropDown();
                if(i%3==0)action.PerformClick();
                if(i%3==1)entry.HideDropDown();
                menu.Close();
                Application.DoEvents();
                if(menu.IsDisposed||menu.Visible)throw new Exception("closed menu was destroyed or not hidden");
                window.PrepareDevices();
                if(!entry.IsDisposed)throw new Exception("entry leak");
            }
            if(calls!=10)throw new Exception("unexpected action count");
        }
        if(!menu.IsDisposed)throw new Exception("menu leak");
        Console.WriteLine("Device menu lifecycle passed");
    }
}
