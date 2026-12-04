package com.killeen.taskflow.config.oauth;

import org.springframework.http.MediaType;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.stereotype.Controller;

/**
 * Sign-in page for the OAuth authorization flow. Lives under /oauth2 because the Angular app owns /login.
 * Spring Security processes the POST; this only renders the form.
 */
@Controller
public class OAuthLoginController {

    public static final String LOGIN_PAGE = "/oauth2/login";

    // shortcut: unstyled inline HTML, upgrade to a page matching the Angular UI when branding the OAuth flow
    @GetMapping(value = LOGIN_PAGE, produces = MediaType.TEXT_HTML_VALUE)
    @ResponseBody
    public String loginPage(CsrfToken csrfToken, @RequestParam(required = false) String error) {
        String errorHtml = error == null ? "" : "<p role=\"alert\">Invalid email or password, or email not verified.</p>";
        return """
                <!doctype html>
                <html lang="en">
                <head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
                <title>Sign in to TaskFlow</title></head>
                <body>
                <main>
                <h1>Sign in to TaskFlow</h1>
                %s
                <form method="post" action="%s">
                  <label for="username">Email</label>
                  <input id="username" name="username" type="email" autocomplete="username" required autofocus>
                  <label for="password">Password</label>
                  <input id="password" name="password" type="password" autocomplete="current-password" required>
                  <input type="hidden" name="%s" value="%s">
                  <button type="submit">Sign in</button>
                </form>
                </main>
                </body>
                </html>
                """.formatted(errorHtml, LOGIN_PAGE, csrfToken.getParameterName(), csrfToken.getToken());
    }
}
