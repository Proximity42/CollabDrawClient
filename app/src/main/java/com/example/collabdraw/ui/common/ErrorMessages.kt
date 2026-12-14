package com.example.collabdraw.ui.common

import java.io.IOException
import retrofit2.HttpException

fun Throwable.toUserMessage(): String =
    when (this) {
        is HttpException ->
            when (code()) {
                400 -> "Некорректный запрос"
                401 -> "Неверный email или пароль"
                403 -> "Доступ запрещён"
                404 -> "Данные не найдены"
                422 -> "Проверьте введённые данные"
                else -> "Ошибка сервера (${code()})"
            }

        is IOException ->
            "Нет соединения с сервером. Проверьте, запущен ли сервер."

        else ->
            message?.takeIf { it.isNotBlank() } ?: "Неизвестная ошибка"
    }

fun Throwable.isUnauthorized(): Boolean =
    this is HttpException && code() == 401
