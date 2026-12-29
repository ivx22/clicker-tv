package tv.clicker;

import android.app.Activity;
import android.graphics.Color;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.net.Inet4Address;

/** Shows the address to open on a phone. */
public final class MainActivity extends Activity {
    private TextView text, tip;
    private Button forget;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setGravity(Gravity.CENTER);
        l.setBackgroundColor(Color.rgb(23, 25, 31));
        text = new TextView(this);
        text.setTextColor(Color.rgb(242, 239, 233));
        text.setTextSize(26);
        text.setGravity(Gravity.CENTER);
        text.setPadding(0, 0, 0, 60);
        forget = new Button(this);
        forget.setText("Unpair all phones");
        forget.setTextColor(Color.rgb(242, 239, 233));
        forget.setOnClickListener(v -> { if (RemoteService.live != null) RemoteService.live.forgetPhones(); refresh(); });
        l.addView(text);
        l.addView(forget, new LinearLayout.LayoutParams(-2, -2));
        tip = new TextView(this);
        tip.setText("Tip: reserve this address for the TV in your router (often called Static DHCP),\nso the page saved on your phone keeps working.");
        tip.setTextColor(Color.rgb(165, 168, 177));
        tip.setTextSize(16);
        tip.setGravity(Gravity.CENTER);
        tip.setPadding(0, 60, 0, 0);
        l.addView(tip);
        setContentView(l);
    }

    @Override protected void onResume() { super.onResume(); refresh(); }

    private void refresh() {
        RemoteService s = RemoteService.live;
        String ip = wifiAddress();
        if (s == null) text.setText("Clicker is off\n\nTurn it on in Settings > System > Accessibility");
        else if (ip == null) text.setText("Connect the TV to your home network first");
        else text.setText("On your phone, open\n\nhttp://" + ip + ":" + RemoteService.PORT + "\n\nPaired: " + s.phones());
        forget.setEnabled(s != null && s.phones() > 0);
        tip.setVisibility(s != null && ip != null ? android.view.View.VISIBLE : android.view.View.GONE);
    }

    /** Skips VPNs: phones can't reach a VPN's address. */
    @SuppressWarnings("deprecation")
    private String wifiAddress() {
        ConnectivityManager cm = getSystemService(ConnectivityManager.class);
        for (Network n : cm.getAllNetworks()) {
            NetworkCapabilities c = cm.getNetworkCapabilities(n);
            LinkProperties p = cm.getLinkProperties(n);
            if (c == null || p == null || c.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue;
            for (LinkAddress a : p.getLinkAddresses())
                if (a.getAddress() instanceof Inet4Address && a.getAddress().isSiteLocalAddress()) return a.getAddress().getHostAddress();
        }
        return null;
    }
}
