import android.content.res.Configuration;
import android.os.LocaleList;

/** Changes the language of the whole test phone while everything keeps running, the way the page Languages of its settings does.
 *  shoot.py builds it and runs it with app_process, as root. */
public class PhoneLocale {
    public static void main(String[] args) throws Exception {
        Object am = Class.forName("android.app.ActivityManager").getMethod("getService").invoke(null);
        Class<?> api = Class.forName("android.app.IActivityManager");
        Configuration c = (Configuration) api.getMethod("getConfiguration").invoke(am);
        c.setLocales(LocaleList.forLanguageTags(args[0]));
        Configuration.class.getField("userSetLocale").setBoolean(c, true);
        api.getMethod("updatePersistentConfigurationWithAttribution", Configuration.class, String.class, String.class).invoke(am, c, "com.android.shell", null);
        System.out.println("phone language: " + args[0]);
    }
}
