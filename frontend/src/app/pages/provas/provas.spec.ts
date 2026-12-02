import { describe, expect, it } from 'vitest';
import { lerNomeDoInep } from './provas';

describe('Provas — ano e dia pelo nome do arquivo do INEP', () => {
  it('lê o nome exatamente como o INEP publica', () => {
    expect(lerNomeDoInep('2023_PV_impresso_D2_CD7.pdf', 2026)).toEqual({ ano: 2023, dia: 'EXATAS' });
    expect(lerNomeDoInep('2022_PV_impresso_D1_CD1.pdf', 2026)).toEqual({ ano: 2022, dia: 'HUMANAS' });
    expect(lerNomeDoInep('2024_PV_impresso_D2_CD12.pdf', 2026)).toEqual({ ano: 2024, dia: 'EXATAS' });
  });

  it('qualquer nome fora do padrão exato não preenche nada', () => {
    for (const nome of [
      'prova enem 2023.pdf',
      '2023_PV_impresso_D2_CD7 (1).pdf',   // baixado duas vezes
      '2023_pv_impresso_d2_cd7.pdf',       // outra caixa
      '2023_GB_impresso_D2_CD7.pdf',       // é o gabarito, não a prova
      '2023_PV_reaplicacao_D2_CD7.pdf',
      '2023_PV_impresso_D3_CD7.pdf',       // não existe 3º dia
      '2023_PV_impresso_D2_CD7.pdf.pdf',
      'x2023_PV_impresso_D2_CD7.pdf',
    ]) {
      expect(lerNomeDoInep(nome, 2026), nome).toBeNull();
    }
  });

  it('ano impossível não preenche', () => {
    expect(lerNomeDoInep('2008_PV_impresso_D1_CD1.pdf', 2026)).toBeNull(); // antes do formato atual
    expect(lerNomeDoInep('2031_PV_impresso_D1_CD1.pdf', 2026)).toBeNull(); // no futuro
  });
});
