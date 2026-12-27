# Google Drive with your own key

Google lets a file manager into a whole Drive only after a long review of whoever owns the app's key. Strata has
no such review. Instead, you make a key of your own and Google treats you as the owner. It is free, takes about five minutes,
and needs doing once. The same steps are in the app: **Network › Google Drive**.

## Steps

1. **Make a project.** Open [New project](https://console.cloud.google.com/projectcreate), name it `Strata`, and tap **Create**.
2. **Switch on Drive.** Open the [Google Drive API](https://console.cloud.google.com/apis/library/drive.googleapis.com) page,
   check that your new project is chosen at the top, and tap **Enable**.
3. **Fill in the consent page.** Open the [Google Auth Platform](https://console.cloud.google.com/auth/overview) and tap
   **Get started**. App name: `Strata`. Use your own e-mail address in both places. Audience: **External**. Tap **Create**.
4. **Publish it.** On the [Audience](https://console.cloud.google.com/auth/audience) page, tap **Publish app**, then **Confirm**.
   While a project is in *Testing*, Google ends every sign-in after 7 days. Publishing doesn't show your Drive to anyone.
5. **Make the key.** On the [Clients](https://console.cloud.google.com/auth/clients) page, tap **Create client**. Application
   type: **Desktop app**. Tap **Create**, then copy the client ID and the client secret, or download the JSON file. Google shows
   the secret only this once.
6. **Sign in.** In Strata, open **Network › Google Drive**, paste both, and tap **Sign in**. You can also paste the whole text
   of the JSON file into either box. Google warns that it hasn't verified the app. The app is your own, so tap **Advanced**,
   then **Go to Strata**, and allow access.

Choose **Desktop app**, not *Android*. An Android key works for one app signature only and can belong to only one project.

## When something goes wrong

| What you see | What to do |
|---|---|
| "Access blocked" or `access_denied` | The project is still in Testing. Do step 4 |
| Strata asks you to sign in again every week | The same: do step 4, then sign in again |
| `invalid_client`, or "doesn't know this key" | Copy the ID and the secret again, both from the same key |
| `redirect_uri_mismatch` | The key has another type. Make one of the type **Desktop app** |
| "Google Drive API has not been used in project…" | Do step 2 in the project the key belongs to, and wait a few minutes |
| "This app is blocked" on a work or school account | The organisation decides. Ask its administrator |

## Where the key is kept

On your phone, encrypted with a key from the Android Keystore, next to the sign-in itself. It goes only to Google. Don't post
the secret anywhere. To take the access back, remove Strata under [Third-party apps](https://myaccount.google.com/connections)
in your Google account, or delete the project.
