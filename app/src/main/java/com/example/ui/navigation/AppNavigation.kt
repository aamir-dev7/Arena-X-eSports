package com.example.ui.navigation

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import kotlinx.coroutines.launch
import com.example.data.model.*
import com.example.data.repository.TournamentRepository
import com.example.ui.screens.*

// App navigation graph managing screen routes and repository bindings
@Composable
fun AppNavigation(
    repository: TournamentRepository? = null
) {
    val context = LocalContext.current
    val repo = repository ?: remember {
        TournamentRepository(
            context = context.applicationContext
        )
    }
    val navController = rememberNavController()

    val currentUser by repo.currentUser.collectAsState()
    val tournaments by repo.tournaments.collectAsState()
    val registrations by repo.registrations.collectAsState()
    val matchResults by repo.matchResults.collectAsState()
    val matchProofs by repo.matchProofs.collectAsState()
    val walletBalance by repo.walletBalance.collectAsState()
    val usableBalance by repo.usableBalance.collectAsState()
    val bonusBalance by repo.bonusBalance.collectAsState()
    val referralBalance by repo.referralBalance.collectAsState()
    val transactions by repo.transactions.collectAsState()
    val referralConfig by repo.referralConfig.collectAsState()
    val referralItems by repo.referralItems.collectAsState()
    val referralRewards by repo.referralRewards.collectAsState()
    val homeBanners by repo.homeBanners.collectAsState()
    val systemConfig by repo.systemConfig.collectAsState()
    val notifications by repo.notifications.collectAsState()
    val isTournamentsSyncing by repo.isTournamentsSyncing.collectAsState()
    val referralStats = remember(referralItems) { repo.getReferralStats() }
    val referralCode = remember(currentUser) { repo.getReferralCode(currentUser) }
    val referralLink = remember(referralCode) { repo.getReferralLink(referralCode) }

    val registeredTournamentIds = remember(registrations, currentUser) {
        currentUser?.let { user ->
            registrations.filter { it.userId == user.uid }.map { it.tournamentId }.toSet()
        } ?: emptySet()
    }

    val startDestination = "splash"

    NavHost(
        navController = navController,
        startDestination = startDestination,
        enterTransition = {
            slideIntoContainer(
                AnimatedContentTransitionScope.SlideDirection.Start,
                animationSpec = tween(280, easing = FastOutSlowInEasing)
            ) + fadeIn(animationSpec = tween(240))
        },
        exitTransition = {
            slideOutOfContainer(
                AnimatedContentTransitionScope.SlideDirection.Start,
                animationSpec = tween(220, easing = FastOutSlowInEasing)
            ) + fadeOut(animationSpec = tween(200))
        },
        popEnterTransition = {
            slideIntoContainer(
                AnimatedContentTransitionScope.SlideDirection.End,
                animationSpec = tween(280, easing = FastOutSlowInEasing)
            ) + fadeIn(animationSpec = tween(240))
        },
        popExitTransition = {
            slideOutOfContainer(
                AnimatedContentTransitionScope.SlideDirection.End,
                animationSpec = tween(220, easing = FastOutSlowInEasing)
            ) + fadeOut(animationSpec = tween(200))
        }
    ) {
        composable("splash") {
            SplashScreen(
                onSplashFinished = {
                    val nextRoute = if (repo.isUserLoggedIn()) "dashboard" else "auth"
                    navController.navigate(nextRoute) {
                        popUpTo("splash") { inclusive = true }
                    }
                }
            )
        }

        composable("auth") {
            val scope = rememberCoroutineScope()
            val context = androidx.compose.ui.platform.LocalContext.current
            AuthScreen(
                onSignIn = { email, password, onResult ->
                    scope.launch {
                        val (success, errorMsg) = repo.signInWithEmail(email, password)
                        onResult(success, errorMsg)
                        if (success) {
                            navController.navigate("dashboard") {
                                popUpTo("auth") { inclusive = true }
                            }
                        }
                    }
                },
                onSignUpDirect = { email, password, referralCode, onResult ->
                    scope.launch {
                        val (success, errorMsg) = repo.registerDirectAndLogin(email, password, referralCode)
                        onResult(success, errorMsg)
                        if (success) {
                            navController.navigate("dashboard") {
                                popUpTo("auth") { inclusive = true }
                            }
                        }
                    }
                },
                onForgotPassword = { email, onResult ->
                    scope.launch {
                        val (success, msg) = repo.sendPasswordReset(email)
                        onResult(success, msg)
                    }
                },
                onGoogleSignIn = { onResult ->
                    scope.launch {
                        try {
                            val credentialManager = androidx.credentials.CredentialManager.create(context)
                            val serverClientId = try {
                                val resId = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
                                if (resId != 0) context.getString(resId) else ""
                            } catch (_: Exception) {
                                ""
                            }
                            if (serverClientId.isBlank()) {
                                onResult(false, "Google Sign-In is not configured (missing google-services.json).", false)
                                return@launch
                            }
                            val googleIdOption = com.google.android.libraries.identity.googleid.GetGoogleIdOption.Builder()
                                .setFilterByAuthorizedAccounts(false)
                                .setServerClientId(serverClientId)
                                .setAutoSelectEnabled(false)
                                .build()
                            val request = androidx.credentials.GetCredentialRequest.Builder()
                                .addCredentialOption(googleIdOption)
                                .build()
                            val result = credentialManager.getCredential(context, request)
                            val credential = result.credential
                            if (credential is androidx.credentials.CustomCredential &&
                                credential.type == com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
                            ) {
                                val googleIdTokenCredential = com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.createFrom(credential.data)
                                val authCred = com.google.firebase.auth.GoogleAuthProvider.getCredential(googleIdTokenCredential.idToken, null)
                                var isNewUserCreated = false
                                val (ok, msg) = repo.signInWithGoogleCredential(authCred) { _, _ ->
                                    isNewUserCreated = true
                                }
                                onResult(ok, msg, isNewUserCreated)
                                if (ok && !isNewUserCreated) {
                                    navController.navigate("dashboard") {
                                        popUpTo("auth") { inclusive = true }
                                    }
                                }
                            } else {
                                onResult(false, "Unsupported credential returned.", false)
                            }
                        } catch (e: androidx.credentials.exceptions.GetCredentialCancellationException) {
                            onResult(false, "Sign-in cancelled.", false)
                        } catch (e: Exception) {
                            val msg = e.localizedMessage ?: "Google Sign-In failed."
                            android.util.Log.e("ArenaXAuth", "Google sign-in exception: $msg", e)
                            onResult(false, msg, false)
                        }
                    }
                },
                onSetPasswordForGoogleUser = { password, onResult ->
                    scope.launch {
                        val (success, msg) = repo.setupAccountPassword(password)
                        onResult(success, msg)
                        if (success) {
                            navController.navigate("dashboard") {
                                popUpTo("auth") { inclusive = true }
                            }
                        }
                    }
                }
            )
        }

        composable("dashboard") {
            val scope = rememberCoroutineScope()
            val user = currentUser
            val isBanActive = user != null && repo.isBanActive(user)
            if (user != null && isBanActive) {
                BannedAccountScreen(
                    user = user,
                    supportHandle = systemConfig.supportHandle,
                    onLogout = {
                        repo.logout()
                        navController.navigate("auth") {
                            popUpTo(0) { inclusive = true }
                        }
                    }
                )
            } else {
                DashboardScreen(
                    user = user,
                    tournaments = tournaments,
                    registrations = registrations,
                    registeredTournamentIds = registeredTournamentIds,
                    walletBalance = walletBalance,
                    usableBalance = usableBalance,
                    bonusBalance = bonusBalance,
                    referralBalance = referralBalance,
                    transactions = transactions,
                    referralCode = referralCode,
                    referralLink = referralLink,
                    referralStats = referralStats,
                    referralConfig = referralConfig,
                    referralItems = referralItems,
                    referralRewards = referralRewards,
                    homeBanners = homeBanners,
                    notifications = notifications,
                    systemConfig = systemConfig,
                    isSyncing = isTournamentsSyncing,
                    onModeClick = { mode ->
                        navController.navigate("mode_tournaments/${mode.name}")
                    },
                    onTournamentClick = { tournamentId ->
                        navController.navigate("tournament_detail/$tournamentId")
                    },
                    onDepositClick = {
                        navController.navigate("deposit")
                    },
                    onWithdrawClick = {
                        navController.navigate("withdraw")
                    },
                    onViewTransactionsClick = {
                        navController.navigate("transactions")
                    },
                    onRedeemCode = { code ->
                        repo.redeemPromoCode(code)
                    },
                    onClaimGiftCard = { code ->
                        repo.redeemPromoCode(code)
                    },
                    onProfileClick = {
                        // Handled inside DashboardScreen tab state
                    },
                    onNotificationsClick = {
                        // Handled inside DashboardScreen
                    },
                    onUpdateProfile = { ign, ffUid ->
                        repo.updateProfile(ign, ffUid)
                    },
                    onUpdateAvatar = { avatar ->
                        repo.updateProfileAvatar(avatar)
                    },
                    onLogout = {
                        repo.logout()
                        navController.navigate("auth") {
                            popUpTo(0) { inclusive = true }
                        }
                    }
                )
            }
        }

        composable(
            route = "deposit",
            enterTransition = {
                slideIntoContainer(
                    AnimatedContentTransitionScope.SlideDirection.Up,
                    animationSpec = spring(dampingRatio = 0.82f, stiffness = 420f)
                ) + fadeIn(animationSpec = tween(260))
            },
            exitTransition = {
                slideOutOfContainer(
                    AnimatedContentTransitionScope.SlideDirection.Down,
                    animationSpec = tween(220, easing = FastOutSlowInEasing)
                ) + fadeOut(animationSpec = tween(200))
            },
            popEnterTransition = {
                fadeIn(animationSpec = tween(220))
            },
            popExitTransition = {
                slideOutOfContainer(
                    AnimatedContentTransitionScope.SlideDirection.Down,
                    animationSpec = tween(220, easing = FastOutSlowInEasing)
                ) + fadeOut(animationSpec = tween(200))
            }
        ) {
            val scope = rememberCoroutineScope()
            DepositScreen(
                currentBalance = usableBalance,
                totalBalance = walletBalance,
                upiVpa = systemConfig.upiId,
                payeeName = systemConfig.payeeName,
                onInitiateYouPiOrder = { amount, method ->
                    val (orderId, _) = repo.initiateYouPiOrder(amount, method)
                    Pair(orderId.isNotBlank(), orderId)
                },
                onObserveYouPiOrder = { orderId, onApproved ->
                    repo.observeYouPiOrder(orderId) { _ -> onApproved() }
                        ?: com.google.firebase.firestore.ListenerRegistration { }
                },
                onAutoVerifyUpiPayment = { amount, method, orderId, approvalRefNo, rawResponse ->
                    val (success, msg) = repo.completeAutomaticYouPiPayment(
                        amount = amount,
                        method = method,
                        orderId = orderId,
                        approvalRefNo = approvalRefNo,
                        rawResponse = rawResponse
                    )
                    android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_LONG).show()
                    if (success) {
                        navController.popBackStack()
                    }
                    Pair(success, msg)
                },
                onBackClick = { navController.popBackStack() }
            )
        }

        composable(
            route = "withdraw",
            enterTransition = {
                slideIntoContainer(
                    AnimatedContentTransitionScope.SlideDirection.Up,
                    animationSpec = spring(dampingRatio = 0.82f, stiffness = 420f)
                ) + fadeIn(animationSpec = tween(260))
            },
            exitTransition = {
                slideOutOfContainer(
                    AnimatedContentTransitionScope.SlideDirection.Down,
                    animationSpec = tween(220, easing = FastOutSlowInEasing)
                ) + fadeOut(animationSpec = tween(200))
            },
            popEnterTransition = {
                fadeIn(animationSpec = tween(220))
            },
            popExitTransition = {
                slideOutOfContainer(
                    AnimatedContentTransitionScope.SlideDirection.Down,
                    animationSpec = tween(220, easing = FastOutSlowInEasing)
                ) + fadeOut(animationSpec = tween(200))
            }
        ) {
            WithdrawScreen(
                usableBalance = usableBalance,
                totalBalance = walletBalance,
                isVerified = true,
                userEmail = currentUser?.email ?: "",
                onWithdrawSubmit = { amount, destination, isUpi ->
                    repo.withdrawCash(amount, destination, isUpi).first
                },
                onBackClick = { navController.popBackStack() }
            )
        }

        composable("transactions") {
            TransactionHistoryScreen(
                transactions = transactions,
                onBackClick = { navController.popBackStack() }
            )
        }

        composable("referral") {
            ReferralScreen(
                referralCode = referralCode,
                referralLink = referralLink,
                stats = referralStats,
                config = referralConfig,
                referralItems = referralItems,
                rewardHistory = referralRewards,
                onBackClick = { navController.popBackStack() },
                onTabSelected = { _ ->
                    navController.popBackStack()
                }
            )
        }

        composable(
            route = "mode_tournaments/{mode}",
            arguments = listOf(navArgument("mode") { type = NavType.StringType }),
            enterTransition = {
                slideIntoContainer(
                    AnimatedContentTransitionScope.SlideDirection.Left,
                    animationSpec = tween(260, easing = FastOutSlowInEasing)
                ) + fadeIn(animationSpec = tween(220))
            },
            exitTransition = {
                slideOutOfContainer(
                    AnimatedContentTransitionScope.SlideDirection.Left,
                    animationSpec = tween(220, easing = FastOutSlowInEasing)
                ) + fadeOut(animationSpec = tween(180))
            },
            popEnterTransition = {
                slideIntoContainer(
                    AnimatedContentTransitionScope.SlideDirection.Right,
                    animationSpec = tween(260, easing = FastOutSlowInEasing)
                ) + fadeIn(animationSpec = tween(220))
            },
            popExitTransition = {
                slideOutOfContainer(
                    AnimatedContentTransitionScope.SlideDirection.Right,
                    animationSpec = tween(220, easing = FastOutSlowInEasing)
                ) + fadeOut(animationSpec = tween(180))
            }
        ) { backStackEntry ->
            val modeStr = backStackEntry.arguments?.getString("mode") ?: FFMode.BATTLE_ROYALE.name
            val mode = try { FFMode.valueOf(modeStr) } catch (e: Exception) { FFMode.BATTLE_ROYALE }

            ModeTournamentsScreen(
                mode = mode,
                tournaments = tournaments,
                registeredTournamentIds = registeredTournamentIds,
                usableBalance = usableBalance,
                user = currentUser,
                isSyncing = isTournamentsSyncing,
                onTournamentClick = { tournamentId ->
                    navController.navigate("tournament_detail/$tournamentId")
                },
                onDepositClick = {
                    navController.navigate("deposit")
                },
                onRegisterTournament = { tId, ign, ffUid, teamName, teammates, saveFfUid ->
                    when (val res = repo.registerForTournament(tId, ign, ffUid, teamName, teammates, saveFfUid = saveFfUid)) {
                        is RegistrationResult.Success -> null
                        is RegistrationResult.InsufficientBalance -> "Insufficient balance! Need ₹${res.shortfall.toInt()} more in Wallet."
                        is RegistrationResult.SlotsFull -> "Tournament slots are full."
                        is RegistrationResult.AlreadyRegistered -> "You are already registered."
                        is RegistrationResult.InvalidData -> res.reason
                    }
                },
                onBackClick = { navController.popBackStack() }
            )
        }

        composable(
            route = "tournament_detail/{tournamentId}",
            arguments = listOf(navArgument("tournamentId") { type = NavType.StringType }),
            enterTransition = {
                slideIntoContainer(
                    AnimatedContentTransitionScope.SlideDirection.Left,
                    animationSpec = tween(260, easing = FastOutSlowInEasing)
                ) + fadeIn(animationSpec = tween(220))
            },
            exitTransition = {
                slideOutOfContainer(
                    AnimatedContentTransitionScope.SlideDirection.Left,
                    animationSpec = tween(220, easing = FastOutSlowInEasing)
                ) + fadeOut(animationSpec = tween(180))
            },
            popEnterTransition = {
                slideIntoContainer(
                    AnimatedContentTransitionScope.SlideDirection.Right,
                    animationSpec = tween(260, easing = FastOutSlowInEasing)
                ) + fadeIn(animationSpec = tween(220))
            },
            popExitTransition = {
                slideOutOfContainer(
                    AnimatedContentTransitionScope.SlideDirection.Right,
                    animationSpec = tween(220, easing = FastOutSlowInEasing)
                ) + fadeOut(animationSpec = tween(180))
            }
        ) { backStackEntry ->
            val tournamentId = backStackEntry.arguments?.getString("tournamentId") ?: ""
            val tournament = repo.getTournament(tournamentId)
            val userReg = repo.getUserRegistration(tournamentId)

            if (tournament != null) {
                TournamentDetailScreen(
                    tournament = tournament,
                    registration = userReg,
                    usableBalance = usableBalance,
                    user = currentUser,
                    onDepositClick = {
                        navController.navigate("deposit")
                    },
                    onRegisterConfirm = { ign, ffUid, teamName, teammates, saveFfUid ->
                        when (val res = repo.registerForTournament(tournamentId, ign, ffUid, teamName, teammates, saveFfUid = saveFfUid)) {
                            is RegistrationResult.Success -> null
                            is RegistrationResult.InsufficientBalance -> "Insufficient balance! Need ₹${res.shortfall.toInt()} more in Wallet."
                            is RegistrationResult.SlotsFull -> "Tournament slots are full."
                            is RegistrationResult.AlreadyRegistered -> "You are already registered in Slot #${res.existingSlot}."
                            is RegistrationResult.InvalidData -> res.reason
                        }
                    },
                    onViewRoomClick = {
                        navController.navigate("match_room/$tournamentId")
                    },
                    onViewResultsClick = {
                        navController.navigate("results/$tournamentId")
                    },
                    onBackClick = { navController.popBackStack() }
                )
            }
        }

        composable(
            route = "join_registration/{tournamentId}",
            arguments = listOf(navArgument("tournamentId") { type = NavType.StringType })
        ) { backStackEntry ->
            val tournamentId = backStackEntry.arguments?.getString("tournamentId") ?: ""
            val tournament = repo.getTournament(tournamentId)

            if (tournament != null) {
                JoinRegistrationScreen(
                    tournament = tournament,
                    user = currentUser,
                    onConfirmRegistration = { ign, ffUid, teamName, saveFfUid ->
                        when (val res = repo.registerForTournament(tournamentId, ign, ffUid, teamName, saveFfUid = saveFfUid)) {
                            is RegistrationResult.Success -> Result.success(res.registration)
                            is RegistrationResult.InsufficientBalance -> Result.failure(Exception("Insufficient balance"))
                            is RegistrationResult.SlotsFull -> Result.failure(Exception("Slots full"))
                            is RegistrationResult.AlreadyRegistered -> Result.failure(Exception("Already joined"))
                            is RegistrationResult.InvalidData -> Result.failure(Exception(res.reason))
                        }
                    },
                    onRegistrationSuccess = {
                        navController.navigate("match_room/$tournamentId") {
                            popUpTo("tournament_detail/$tournamentId") { inclusive = true }
                        }
                    },
                    onBackClick = { navController.popBackStack() }
                )
            }
        }

        composable(
            route = "match_room/{tournamentId}",
            arguments = listOf(navArgument("tournamentId") { type = NavType.StringType })
        ) { backStackEntry ->
            val tournamentId = backStackEntry.arguments?.getString("tournamentId") ?: ""
            val tournament = repo.getTournament(tournamentId)
            val userReg = repo.getUserRegistration(tournamentId)

            if (tournament != null) {
                ActiveMatchRoomScreen(
                    tournament = tournament,
                    registration = userReg,
                    onSubmitProof = { _, _, _ ->
                        // Scores are recorded officially by the room host in the admin panel.
                        Pair(false, "Official standings are recorded directly by the Room Admin.")
                    },
                    onViewResultsClick = {
                        navController.navigate("results/$tournamentId")
                    },
                    onBackClick = { navController.popBackStack() }
                )
            }
        }

        composable(
            route = "results/{tournamentId}",
            arguments = listOf(navArgument("tournamentId") { type = NavType.StringType })
        ) { backStackEntry ->
            val tournamentId = backStackEntry.arguments?.getString("tournamentId") ?: ""
            val tournament = repo.getTournament(tournamentId)
            val results = matchResults[tournamentId] ?: emptyList()

            if (tournament != null) {
                ResultLeaderboardScreen(
                    tournament = tournament,
                    results = results,
                    onBackClick = { navController.popBackStack() }
                )
            }
        }

        composable("profile") {
            val scope = rememberCoroutineScope()
            ProfileScreen(
                user = currentUser,
                supportHandle = systemConfig.supportHandle,
                onUpdateProfile = { ign, ffUid ->
                    repo.updateProfile(ign, ffUid)
                },
                onUpdateAvatar = { avatar ->
                    repo.updateProfileAvatar(avatar)
                },
                onLogout = {
                    repo.logout()
                    navController.navigate("auth") {
                        popUpTo(0) { inclusive = true }
                    }
                },
                onBackClick = { navController.popBackStack() }
            )
        }
    }
}
