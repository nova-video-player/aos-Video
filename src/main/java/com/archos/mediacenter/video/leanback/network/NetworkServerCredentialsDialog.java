// Copyright 2022 Courville Software
//
// Licensed under the Apache License, Version 2.0 (the "License");
// you may not use this file except in compliance with the License.
// You may obtain a copy of the License at
//
//      http://www.apache.org/licenses/LICENSE-2.0
//
// Unless required by applicable law or agreed to in writing, software
// distributed under the License is distributed on an "AS IS" BASIS,
// WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
// See the License for the specific language governing permissions and
// limitations under the License.

package com.archos.mediacenter.video.leanback.network;

import com.archos.filecorelibrary.NetworkHost;
import com.archos.filecorelibrary.ProfileStorage;

import android.app.Dialog;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.method.HideReturnsTransformationMethod;
import android.text.method.PasswordTransformationMethod;
import android.view.View;
import android.view.View.OnClickListener;
import android.widget.AdapterView;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.DialogFragment;
import androidx.preference.PreferenceManager;

import com.archos.filecorelibrary.samba.NetworkCredentialsDatabase;
import com.archos.filecorelibrary.samba.NetworkCredentialsDatabase.Credential;
import com.archos.filecorelibrary.MetaFile2Factory;
import com.archos.mediacenter.filecoreextension.UriUtils;
import com.archos.mediacenter.video.R;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class NetworkServerCredentialsDialog extends DialogFragment {

    // Note: this is both used in the leanback and the mobile interface in network shortcuts

    private static final Logger log = LoggerFactory.getLogger(NetworkServerCredentialsDialog.class);

    private AlertDialog mDialog;
    private SharedPreferences mPreferences;
    private String mUsername="";
    private String mPassword="";
    private int mPort=-1;
    private int mType=-1;
    private String mRemote="";
    private onConnectClickListener mOnConnectClick;
    final private static String NET_LATEST_TYPE = ProfileStorage.name("NET_LATEST_TYPE");
    final private static String NET_LATEST_ADDRESS = ProfileStorage.name("NET_LATEST_ADDRESS");
    final private static String NET_LATEST_PORT = ProfileStorage.name("NET_LATEST_PORT");
    final private static String NET_LATEST_USERNAME = ProfileStorage.name("NET_LATEST_USERNAME");
    final private static String NET_LATEST_DOMAIN = ProfileStorage.name("NET_LATEST_DOMAIN");
    final private static String NET_LATEST_PATH = ProfileStorage.name("NET_LATEST_PATH");

    final public static String USERNAME = "username";
    final public static String REMOTE = "remote_address";
    final public static String PORT = "port";
    final public static String PASSWORD = "password";
    final public static String TYPE = "type";
    final public static String PATH = "path";
    final public static String DOMAIN = "domain";
    private OnClickListener mOnCancelClickListener;
    private String mPath = "";
    private String mDomain = "";
    private EditText portEt;
    private EditText addressEt;
    private EditText domainEt;

    private String buildCredentialUri(String scheme, String remote, int port, String path) {
        String normalizedPath = path;
        if (normalizedPath == null || normalizedPath.isEmpty()) {
            normalizedPath = "/";
        } else if (!normalizedPath.startsWith("/")) {
            normalizedPath = "/" + normalizedPath;
        }
        return scheme + "://" + NetworkHost.forUri(remote) + (port != -1 ? ":" + port : "") + com.archos.filecorelibrary.FileUtils.escapeUriPathDelimiters(normalizedPath);
    }

    public interface onConnectClickListener {
        public void onConnectClick(String username, String path, String password, int port, int type, String remote, String domain);
    }
    public NetworkServerCredentialsDialog(){ }
    @Override
    public Dialog onCreateDialog(Bundle savedInstanceState) {
        Bundle args  = getArguments();
        if(args != null){
            mUsername = args.getString(USERNAME, "");
            mPassword = args.getString(PASSWORD, "");
            mPort = args.getInt(PORT, -1);
            mType = args.getInt(TYPE, 0);
            mPath = args.getString(PATH, "");
            mRemote = args.getString(REMOTE, "");
            mDomain = args.getString(DOMAIN, "");
        }
        mPreferences = PreferenceManager.getDefaultSharedPreferences(getActivity());
        // Get latest values from preference
        if(mUsername.isEmpty()&&mPassword.isEmpty()&&mPort==-1&&mType==-1&&mRemote.isEmpty()){
            mRemote = mPreferences.getString(NET_LATEST_ADDRESS, "");
            mUsername = mPreferences.getString(NET_LATEST_USERNAME, "");
            mType = mPreferences.getInt(NET_LATEST_TYPE, 0);
            mPort = mPreferences.getInt(NET_LATEST_PORT, -1);
            mPath = mPreferences.getString(NET_LATEST_PATH, "");
            mDomain = mPreferences.getString(NET_LATEST_DOMAIN, "");
        }
        if(mPassword.isEmpty()&&!mRemote.isEmpty()){
            NetworkCredentialsDatabase database = NetworkCredentialsDatabase.getInstance();
            String uriToBuild = buildCredentialUri(UriUtils.getTypeUri(mType), mRemote, mPort, mPath);
            if (log.isDebugEnabled()) log.debug("onCreateDialog: uriToBuild={}", uriToBuild);

            Credential cred = database.getCredential(uriToBuild);
            if(cred!=null){
                mPassword= cred.getPassword();
                mDomain = cred.getDomain();
            }
        }
        final View v = getActivity().getLayoutInflater().inflate(R.layout.network_credential_layout, null);
        final Spinner typeSp = (Spinner)v.findViewById(R.id.ssh_spinner);
        addressEt = (EditText)v.findViewById(R.id.remote);
        portEt = (EditText)v.findViewById(R.id.port);
        final EditText usernameEt = (EditText)v.findViewById(R.id.username);
        final EditText passwordEt = (EditText)v.findViewById(R.id.password);
        final EditText pathEt = (EditText)v.findViewById(R.id.path);
        final EditText domainEt = (EditText)v.findViewById(R.id.domain);
        final CheckBox savePassword = (CheckBox)v.findViewById(R.id.save_password);
        final CheckBox showPassword = (CheckBox)v.findViewById(R.id.show_password_checkbox);
        v.findViewById(R.id.domain).setVisibility(View.GONE);

        typeSp.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parentView, View selectedItemView, int position, long id) {
                if (UriUtils.requiresDomain(position)) v.findViewById(R.id.domain).setVisibility(View.VISIBLE);
                else {
                    ((EditText) v.findViewById(R.id.domain)).setText("");
                    v.findViewById(R.id.domain).setVisibility(View.GONE);
                }
            }
            @Override
            public void onNothingSelected(AdapterView<?> parentView) {
                if (UriUtils.requiresDomain(mType))
                    v.findViewById(R.id.domain).setVisibility(View.VISIBLE);
                else v.findViewById(R.id.domain).setVisibility(View.GONE);
            }
        });

        showPassword.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton compoundButton, boolean b) {
                if(!b)
                    passwordEt.setTransformationMethod(PasswordTransformationMethod.getInstance());
                else
                    passwordEt.setTransformationMethod(HideReturnsTransformationMethod.getInstance());
            }
        });
        int type = mType;
        typeSp.setSelection(type);
        addressEt.setText(mRemote);
        pathEt.setText(mPath);
        int portInt =  mPort;
        String portString = (portInt!=-1) ? Integer.toString(portInt) : "";
        portEt.setText(portString);
        if (log.isDebugEnabled()) log.debug("onCreateDialog: username={}, domain={}, port={}, remote={}, path={}; type={}", mUsername, mDomain, mPort, mRemote, mPath, mType);
        usernameEt.setText(mUsername);
        passwordEt.setText(mPassword);
        if (UriUtils.requiresDomain(type)) domainEt.setText(mDomain);

        AlertDialog.Builder builder = new AlertDialog.Builder(getActivity())
        .setTitle(R.string.browse_ftp_server)
        .setView(v)
        .setNegativeButton(android.R.string.cancel, new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialogInterface, int i) {
                handleCancel();
            }
        })
        .setPositiveButton(android.R.string.ok,new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface dialog,int id) {

                String username = usernameEt.getText().toString().trim();
                final String password = passwordEt.getText().toString();
                String domain = domainEt.getText().toString().trim();

                final int type = typeSp.getSelectedItemPosition();
                final String address = addressEt.getText().toString().trim();
                String path = pathEt.getText().toString().trim();

                if (domain.isEmpty() && UriUtils.requiresDomain(type)) {
                    int ci = username.indexOf('@');
                    if (ci > 0) {
                        domain = username.substring(ci + 1).trim();
                        username = username.substring(0, ci).trim();
                    } else {
                        ci = username.indexOf('\\');
                        if (ci > 0) {
                            domain = username.substring(0, ci).trim();
                            username = username.substring(ci + 1).trim();
                        }
                    }
                }

                int port = -1;
                if (! portEt.getText().toString().isEmpty()) {
                    try {
                        port = Integer.parseInt(portEt.getText().toString());
                    } catch (NumberFormatException e) {
                        // rejected by the port validation below, which reports it
                        port = Integer.MIN_VALUE;
                    }
                }

                String scheme = "";
                scheme = UriUtils.getTypeUri(type);

                // webdav(s) empty user means anonymous
                if (username.equals("") && UriUtils.emptyCredentialMeansAnonymous(scheme))
                    username = "anonymous";

                boolean validUri = true;
                // one message per submission: the specific reason when known, else the generic one
                int errorRes = R.string.ssh_remote_address_error;

                // username can be empty with samba guest shares (UriUtils.requiresDomain(type))
                if (username.equals("") && ! UriUtils.requiresDomain(type)) {
                    if (log.isDebugEnabled()) log.debug("onClick: invalid credential, username empty and not smb protocol");
                    validUri = false;
                }
                // path needs to start by a "/"
                if(path.isEmpty()||!path.startsWith("/"))
                    path = "/"+path;

                if (! UriUtils.isValidHost(address)) {
                    errorRes = NetworkHost.isScopedIPv6(address) ? R.string.invalid_host_scoped_ipv6 : R.string.invalid_host;
                    log.warn("onClick: invalid host: {}", address);
                    validUri = false;
                } else if (! UriUtils.isValidPort(port)) {
                    errorRes = R.string.invalid_port;
                    log.warn("onClick: invalid port: {}", port);
                    validUri = false;
                } else if (! UriUtils.isValidPath(path)) {
                    errorRes = R.string.invalid_path;
                    log.warn("onClick: invalid path: {}", path);
                    validUri = false;
                }

                if (log.isDebugEnabled()) log.debug("onClick: scheme={}, username={}, domain={}, port={}, remote={}, path={}; type={}, validUri={}", scheme, username, domain, port, address, path, type, validUri);

                if(validUri){

                    if (port == -1) {
                        port = MetaFile2Factory.defaultPortForProtocol(scheme);
                    }

                    // Store new values to preferences
                    mPreferences.edit()
                            .putInt(NET_LATEST_TYPE, type)
                            .putString(NET_LATEST_ADDRESS, address)
                            .putInt(NET_LATEST_PORT, port)
                            .putString(NET_LATEST_USERNAME, username)
                            .putString(NET_LATEST_DOMAIN, domain)
                            .putString(NET_LATEST_PATH, path)
                            .apply();

                    String uriToBuild = buildCredentialUri(scheme, address, port, path);
                    if (log.isDebugEnabled()) log.debug("onCreateDialog: username={}, domain={}, port={}, remote={}, path={}; type={}", mUsername, mDomain, mPort, mRemote, mPath, mType);
                    Credential cred = new Credential(username, password, uriToBuild, domain, true);
                    if(savePassword.isChecked())
                        NetworkCredentialsDatabase.getInstance().saveCredential(cred);
                    else
                        NetworkCredentialsDatabase.getInstance().addCredential(cred);
                    if(mOnConnectClick!=null){
                        mOnConnectClick.onConnectClick(cred.getUsername(), path, password, port, type, address, cred.getDomain());
                    }
                }
                else
                    Toast.makeText(getActivity(), getString(errorRes), Toast.LENGTH_SHORT).show();
            }});
        mDialog = builder.create();

        return mDialog;

    }

    private boolean mCancelHandled = false;

    private void handleCancel() {
        if (!mCancelHandled) {
            mCancelHandled = true;
            if (mOnCancelClickListener != null) {
                mOnCancelClickListener.onClick(null);
            }
        }
    }

    @Override
    public void onCancel(DialogInterface dialog) {
        super.onCancel(dialog);
        handleCancel();
    }

    public void setOnConnectClickListener(onConnectClickListener onConnectClick) {
        mOnConnectClick = onConnectClick;
    }
    public void setOnCancelClickListener(OnClickListener onClickListener) {
        mOnCancelClickListener = onClickListener;
    }

}
