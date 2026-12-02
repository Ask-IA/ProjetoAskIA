import { Component, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { FormBuilder, FormGroup, ReactiveFormsModule, Validators, AbstractControl, ValidationErrors } from '@angular/forms';
import { AuthService } from '../../services/auth.service';
import { Icone } from '../../shared/icone';
import { BotaoAcessibilidade } from '../../shared/botao-acessibilidade/botao-acessibilidade';

/** Tamanho mínimo da senha. O MESMO valor é validado no backend (UserService). */
export const TAMANHO_MINIMO_SENHA = 6;

// valida se "password" e "confirmPassword" são iguais
function passwordsMatchValidator(group: AbstractControl): ValidationErrors | null {
  const password = group.get('password')?.value;
  const confirmPassword = group.get('confirmPassword')?.value;
  return password === confirmPassword ? null : { passwordsMismatch: true };
}

@Component({
  selector: 'app-cadastro',
  imports: [RouterLink, ReactiveFormsModule, Icone, BotaoAcessibilidade],
  templateUrl: './cadastro.html',
  styleUrl: './cadastro.css',
})
export class Cadastro {
  form: FormGroup;

  // signals: a resposta do backend chega de forma assíncrona e, no modo
  // zoneless, só o signal avisa o Angular para redesenhar a tela.
  errorMessage = signal('');
  loading = signal(false);

  // "olhinhos" — um para cada campo de senha
  mostrarSenha = signal(false);
  mostrarConfirmacao = signal(false);

  readonly tamanhoMinimo = TAMANHO_MINIMO_SENHA;

  constructor(
    private fb: FormBuilder,
    private authService: AuthService,
    private router: Router
  ) {
    this.form = this.fb.group(
      {
        email: ['', [Validators.required, Validators.email]],
        // o nome também serve para entrar; "@" é o que separa nome de e-mail no login
        name: ['', [Validators.required, Validators.pattern(/^[^@]+$/)]],
        password: ['', [Validators.required, Validators.minLength(TAMANHO_MINIMO_SENHA)]],
        confirmPassword: ['', Validators.required],
      },
      { validators: passwordsMatchValidator }
    );
  }

  /** Quantos caracteres a senha tem agora (para a dica ao vivo). */
  get tamanhoSenha(): number {
    return (this.form.get('password')?.value ?? '').length;
  }

  /** Quantos ainda faltam para o mínimo (0 quando já atingiu). */
  get faltamNaSenha(): number {
    return Math.max(this.tamanhoMinimo - this.tamanhoSenha, 0);
  }

  onSubmit(): void {
    this.errorMessage.set('');

    if (this.form.invalid) {
      // mensagem específica por problema, em vez de uma genérica
      const senha = this.form.get('password');
      if (this.form.get('email')?.invalid) {
        this.errorMessage.set('Informe um e-mail válido.');
      } else if (this.form.get('name')?.invalid) {
        this.errorMessage.set(
          this.form.get('name')?.hasError('pattern') ? 'O nome não pode conter @.' : 'Informe seu nome.'
        );
      } else if (senha?.hasError('required')) {
        this.errorMessage.set('Informe uma senha.');
      } else if (senha?.hasError('minlength')) {
        this.errorMessage.set(`A senha precisa ter pelo menos ${this.tamanhoMinimo} caracteres.`);
      } else if (this.form.errors?.['passwordsMismatch']) {
        this.errorMessage.set('As senhas não coincidem.');
      } else {
        this.errorMessage.set('Preencha todos os campos corretamente.');
      }
      return;
    }

    this.loading.set(true);
    const { email, name, password } = this.form.value;

    this.authService.register({ email, name, password }).subscribe({
      next: () => {
        // /register só cria a conta, não abre sessão — por isso logamos em
        // seguida com as mesmas credenciais. Resultado: quem acabou de criar
        // a conta cai direto no app, sem ter que digitar tudo de novo no login.
        this.authService.login({ login: email, password }).subscribe({
          next: () => {
            this.loading.set(false);
            this.router.navigateByUrl('/app');
          },
          error: () => {
            // Conta criada com sucesso; só o login automático falhou (ex.: rede
            // caiu nesse meio-tempo). Manda pro login normal, já com o e-mail
            // preenchido, em vez de fazer a pessoa repetir o cadastro.
            this.loading.set(false);
            this.router.navigate(['/login'], { queryParams: { email } });
          },
        });
      },
      error: (err) => {
        this.loading.set(false);
        this.errorMessage.set(err.error?.message ?? 'Não foi possível cadastrar. Tente novamente.');
      },
    });
  }
}
