package dev.chanflow.next;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import android.view.ViewGroup;
import android.webkit.WebView;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.assertEquals;

@RunWith(AndroidJUnit4.class)
public class ReaderTest {
    @Test public void bundledReaderCanOpenSettingsAndReturnOffline() throws Exception {
        try (ActivityScenario<ReaderActivity> scenario = ActivityScenario.launch(ReaderActivity.class)) {
            String result = "";
            for (int attempt = 0; attempt < 40; attempt++) {
                ArrayBlockingQueue<String> answer = new ArrayBlockingQueue<>(1);
                scenario.onActivity(activity -> {
                    ViewGroup root = activity.findViewById(android.R.id.content);
                    WebView web = (WebView)root.getChildAt(0);
                    web.evaluateJavascript("(()=>{if(!window.readerBack)return false;" +
                        "document.getElementById('settings').click();" +
                        "return document.querySelector('dialog').open && window.readerBack() && !document.querySelector('dialog').open;})()",
                        answer::offer);
                });
                result = answer.poll(2, TimeUnit.SECONDS);
                if ("true".equals(result)) break;
                Thread.sleep(300);
            }
            assertEquals("true", result);
        }
    }
}
