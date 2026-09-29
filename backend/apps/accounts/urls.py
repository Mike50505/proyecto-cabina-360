from django.urls import path

from .views import GoogleLoginView, LoginView, LogoutView, MeView, PasswordChangeView, PasswordResetConfirmView, PasswordResetRequestView, RefreshView, RegistrationView

urlpatterns = [
    path("login/", LoginView.as_view(), name="auth-login"),
    path("register/", RegistrationView.as_view(), name="auth-register"),
    path("google/", GoogleLoginView.as_view(), name="auth-google"),
    path("refresh/", RefreshView.as_view(), name="auth-refresh"),
    path("logout/", LogoutView.as_view(), name="auth-logout"),
    path("me/", MeView.as_view(), name="auth-me"),
    path("password/", PasswordChangeView.as_view(), name="auth-password"),
    path("password/reset/", PasswordResetRequestView.as_view(), name="auth-password-reset-request"),
    path("password/reset/<uid>/<token>/", PasswordResetConfirmView.as_view(), name="auth-password-reset-confirm"),
]
